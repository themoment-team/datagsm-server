package team.themoment.datagsm.web.domain.serverstatus.service

import io.kotest.core.spec.style.DescribeSpec
import io.mockk.every
import io.mockk.justRun
import io.mockk.mockk
import io.mockk.verify
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerType
import team.themoment.datagsm.common.domain.serverstatus.service.ServerStatusRecorder
import team.themoment.datagsm.web.domain.serverstatus.client.ServerHealthCheckClient
import team.themoment.datagsm.web.domain.serverstatus.dto.internal.HealthCheckResult
import team.themoment.datagsm.web.domain.serverstatus.service.impl.CheckServerHealthServiceImpl
import team.themoment.datagsm.web.global.data.ServerHealthCheckEnvironment
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

class CheckServerHealthServiceTest :
    DescribeSpec({

        lateinit var serverHealthCheckClient: ServerHealthCheckClient
        lateinit var serverStatusRecorder: ServerStatusRecorder
        lateinit var checkServerHealthService: CheckServerHealthService

        val environment =
            ServerHealthCheckEnvironment(
                urls =
                    ServerHealthCheckEnvironment.Urls(
                        web = "http://web/v1/health",
                        openapi = "http://openapi/v1/health",
                        oauthAuthorization = "http://authorization/v1/health",
                        oauthUserinfo = "http://userinfo/v1/health",
                    ),
            )
        val clock = Clock.fixed(Instant.parse("2026-12-05T05:02:00Z"), ZoneId.of("Asia/Seoul"))
        val checkedAt = LocalDateTime.of(2026, 12, 5, 14, 2)

        beforeEach {
            serverHealthCheckClient = mockk()
            serverStatusRecorder = mockk()
            checkServerHealthService =
                CheckServerHealthServiceImpl(serverHealthCheckClient, environment, serverStatusRecorder, clock)
            every { serverHealthCheckClient.check(any()) } returns HealthCheckResult(success = true, responseTimeMs = 40L)
            justRun { serverStatusRecorder.recordHealthCheck(any(), any(), any(), any(), any()) }
        }

        describe("CheckServerHealthService 클래스의") {
            describe("execute 메서드는") {
                context("모든 서버가 응답할 때") {
                    it("서버마다 설정된 URL로 한 번씩 확인하고 결과를 기록해야 한다") {
                        // When
                        checkServerHealthService.execute()

                        // Then
                        listOf("web", "openapi", "authorization", "userinfo").forEach { host ->
                            verify(exactly = 1) { serverHealthCheckClient.check("http://$host/v1/health") }
                        }
                        ServerType.entries.forEach { serverType ->
                            verify(exactly = 1) { serverStatusRecorder.recordHealthCheck(serverType, true, 40L, checkedAt, checkedAt) }
                        }
                    }
                }

                context("첫 확인은 실패하고 다시 확인했을 때 성공하면") {
                    it("성공으로 한 번만 기록해야 한다") {
                        // Given
                        every { serverHealthCheckClient.check("http://openapi/v1/health") } returnsMany
                            listOf(
                                HealthCheckResult(success = false, responseTimeMs = 3000L),
                                HealthCheckResult(success = true, responseTimeMs = 50L),
                            )

                        // When
                        checkServerHealthService.execute()

                        // Then
                        verify(exactly = 2) { serverHealthCheckClient.check("http://openapi/v1/health") }
                        verify(exactly = 1) { serverStatusRecorder.recordHealthCheck(ServerType.OPENAPI, any(), any(), any(), any()) }
                        verify(exactly = 1) { serverStatusRecorder.recordHealthCheck(ServerType.OPENAPI, true, 50L, checkedAt, checkedAt) }
                    }
                }

                context("두 번 연속 확인에 실패하면") {
                    it("실패로 한 번만 기록해야 한다") {
                        // Given
                        every { serverHealthCheckClient.check("http://openapi/v1/health") } returns
                            HealthCheckResult(success = false, responseTimeMs = 3000L)

                        // When
                        checkServerHealthService.execute()

                        // Then
                        verify(exactly = 2) { serverHealthCheckClient.check("http://openapi/v1/health") }
                        verify(exactly = 1) { serverStatusRecorder.recordHealthCheck(ServerType.OPENAPI, any(), any(), any(), any()) }
                        verify(
                            exactly = 1,
                        ) { serverStatusRecorder.recordHealthCheck(ServerType.OPENAPI, false, 3000L, checkedAt, checkedAt) }
                    }
                }

                context("health 호출에 시간이 걸릴 때") {
                    it("첫 호출 전 시각을 checkedAt, 마지막 호출 후 시각을 finishedAt으로 전달해야 한다") {
                        // Given
                        var now = clock.instant()
                        val tickingClock = mockk<Clock>()
                        every { tickingClock.zone } returns clock.zone
                        every { tickingClock.instant() } answers { now }
                        every { serverHealthCheckClient.check(any()) } answers {
                            now = now.plusSeconds(3)
                            HealthCheckResult(success = false, responseTimeMs = 3000L)
                        }
                        val service =
                            CheckServerHealthServiceImpl(serverHealthCheckClient, environment, serverStatusRecorder, tickingClock)

                        // When
                        service.execute()

                        // Then
                        verify(exactly = 1) {
                            serverStatusRecorder.recordHealthCheck(
                                ServerType.WEB,
                                false,
                                3000L,
                                checkedAt,
                                checkedAt.plusSeconds(6),
                            )
                        }
                    }
                }

                context("매일 정해진 시각에 서버가 꺼지거나 켜지는 중일 때") {
                    it("서버를 확인하지 않아야 한다") {
                        listOf("02:00", "02:09", "08:00", "08:09").forEach { time ->
                            // Given
                            val switchingClock = Clock.fixed(Instant.parse("2026-12-05T$time:00+09:00"), clock.zone)
                            val service =
                                CheckServerHealthServiceImpl(serverHealthCheckClient, environment, serverStatusRecorder, switchingClock)

                            // When
                            service.execute()
                        }

                        // Then
                        verify(exactly = 0) { serverHealthCheckClient.check(any()) }
                        verify(exactly = 0) { serverStatusRecorder.recordHealthCheck(any(), any(), any(), any(), any()) }
                    }
                }

                context("서버가 켜지는 데 필요한 여유 시간이 지났을 때") {
                    it("다시 확인을 시작해야 한다") {
                        // Given
                        val startedClock = Clock.fixed(Instant.parse("2026-12-05T08:10:00+09:00"), clock.zone)
                        val service =
                            CheckServerHealthServiceImpl(serverHealthCheckClient, environment, serverStatusRecorder, startedClock)

                        // When
                        service.execute()

                        // Then
                        verify(exactly = 4) { serverHealthCheckClient.check(any()) }
                    }
                }

                context("한 서버의 결과를 기록하다 예외가 발생할 때") {
                    beforeEach {
                        every { serverStatusRecorder.recordHealthCheck(ServerType.WEB, any(), any(), any(), any()) } throws
                            RuntimeException("DB down")
                    }

                    it("나머지 서버는 계속 확인해야 한다") {
                        // When
                        checkServerHealthService.execute()

                        // Then
                        verify(
                            exactly = 1,
                        ) { serverStatusRecorder.recordHealthCheck(ServerType.OAUTH_USERINFO, true, 40L, checkedAt, checkedAt) }
                    }
                }
            }
        }
    })
