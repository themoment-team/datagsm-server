package team.themoment.datagsm.web.domain.serverstatus.support

import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import team.themoment.datagsm.common.domain.serverstatus.entity.ServerHealthCheckJpaEntity
import team.themoment.datagsm.common.domain.serverstatus.entity.ServerLifecycleEventJpaEntity
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerLifecycleEventType
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerStatus
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerType
import java.time.LocalDateTime

class HourlyServerStatusCalculatorTest :
    DescribeSpec({

        val from = LocalDateTime.of(2026, 12, 5, 14, 0)
        val to = from.plusHours(1)
        val now = from.plusHours(2)

        fun check(
            status: ServerStatus,
            minute: Int,
            responseTimeMs: Long? = null,
            serverType: ServerType = ServerType.OPENAPI,
        ) = ServerHealthCheckJpaEntity().apply {
            this.serverType = serverType
            this.status = status
            this.responseTimeMs = responseTimeMs
            checkedAt = from.plusMinutes(minute.toLong())
        }

        var eventId = 0L

        fun event(
            eventType: ServerLifecycleEventType,
            occurredAt: LocalDateTime,
            serverType: ServerType = ServerType.OPENAPI,
        ) = ServerLifecycleEventJpaEntity().apply {
            id = ++eventId
            this.serverType = serverType
            this.eventType = eventType
            this.occurredAt = occurredAt
        }

        describe("HourlyServerStatusCalculator 클래스의") {
            describe("calculate 메서드는") {
                context("한 시간 안에 정상과 장애 확인 기록이 섞여 있을 때") {
                    it("장애를 대표 상태로 하고 정상 응답만으로 평균 응답 시간을 계산해야 한다") {
                        // Given
                        val checks =
                            listOf(
                                check(ServerStatus.OPERATIONAL, 0, 40L),
                                check(ServerStatus.OUTAGE, 1),
                                check(ServerStatus.OUTAGE, 2),
                                check(ServerStatus.OPERATIONAL, 3, 60L),
                            )

                        // When
                        val result = HourlyServerStatusCalculator.calculate(from, to, now, checks, emptyList())

                        // Then
                        result shouldHaveSize 1
                        val hourly = result.first()
                        hourly.serverType shouldBe ServerType.OPENAPI
                        hourly.hourStart shouldBe from
                        hourly.status shouldBe ServerStatus.OUTAGE
                        hourly.totalCount shouldBe 4
                        hourly.successCount shouldBe 2
                        hourly.avgResponseTimeMs shouldBe 50L
                        hourly.uptime shouldBe 50.0
                    }
                }

                context("배포 중과 정상 확인 기록이 섞여 있을 때") {
                    it("배포 중을 대표 상태로 해야 한다") {
                        // Given
                        val checks = listOf(check(ServerStatus.OPERATIONAL, 0, 40L), check(ServerStatus.DEPLOYING, 1))

                        // When
                        val result = HourlyServerStatusCalculator.calculate(from, to, now, checks, emptyList())

                        // Then
                        result.first().status shouldBe ServerStatus.DEPLOYING
                    }
                }

                context("확인 기록도 시작·종료 기록도 없을 때") {
                    it("결과를 만들지 않아야 한다") {
                        // When
                        val result = HourlyServerStatusCalculator.calculate(from, to, now, emptyList(), emptyList())

                        // Then
                        result.shouldBeEmpty()
                    }
                }

                context("확인 기록 없이 정상 종료 뒤 재시작까지의 구간이 그 시간에 걸칠 때") {
                    it("배포 중으로 계산해야 한다") {
                        // Given
                        val events =
                            listOf(
                                event(ServerLifecycleEventType.STOPPED, from.minusMinutes(5), ServerType.WEB),
                                event(ServerLifecycleEventType.STARTED, from.plusMinutes(3), ServerType.WEB),
                            )

                        // When
                        val result = HourlyServerStatusCalculator.calculate(from, to, now, emptyList(), events)

                        // Then
                        result shouldHaveSize 1
                        result.first().serverType shouldBe ServerType.WEB
                        result.first().status shouldBe ServerStatus.DEPLOYING
                        result.first().totalCount shouldBe 0
                        result.first().uptime shouldBe null
                    }
                }

                context("정상 종료 뒤 배포 제한 시간이 지나도 재시작 기록이 없을 때") {
                    it("제한 시간까지만 배포 중으로 계산해야 한다") {
                        // Given
                        val events = listOf(event(ServerLifecycleEventType.STOPPED, from.plusMinutes(5)))

                        // When
                        val result = HourlyServerStatusCalculator.calculate(from, from.plusHours(2), now, emptyList(), events)

                        // Then
                        result.map { it.hourStart to it.status } shouldBe listOf(from to ServerStatus.DEPLOYING)
                    }
                }

                context("시작 기록이 유실된 뒤 다시 배포했을 때") {
                    it("나중 배포도 배포 중으로 계산해야 한다") {
                        // Given
                        val events =
                            listOf(
                                event(ServerLifecycleEventType.STOPPED, from.minusDays(1)),
                                event(ServerLifecycleEventType.STOPPED, from.plusMinutes(5)),
                                event(ServerLifecycleEventType.STARTED, from.plusMinutes(7)),
                            )

                        // When
                        val result = HourlyServerStatusCalculator.calculate(from, to, now, emptyList(), events)

                        // Then
                        result.first().status shouldBe ServerStatus.DEPLOYING
                    }
                }

                context("재시작이 이전 시간에 끝났을 때") {
                    it("다음 시간에는 배포 중으로 계산하지 않아야 한다") {
                        // Given
                        val events =
                            listOf(
                                event(ServerLifecycleEventType.STOPPED, from.minusMinutes(10)),
                                event(ServerLifecycleEventType.STARTED, from.minusMinutes(8)),
                            )
                        val checks = listOf(check(ServerStatus.OPERATIONAL, 0, 40L))

                        // When
                        val result = HourlyServerStatusCalculator.calculate(from, to, now, checks, events)

                        // Then
                        result.first().status shouldBe ServerStatus.OPERATIONAL
                    }
                }

                context("확인 기록 없이 그 시간에 시작 기록만 있을 때") {
                    it("정상으로 계산해야 한다") {
                        // Given
                        val events = listOf(event(ServerLifecycleEventType.STARTED, from.plusMinutes(58), ServerType.WEB))

                        // When
                        val result = HourlyServerStatusCalculator.calculate(from, to, now, emptyList(), events)

                        // Then
                        result.first().status shouldBe ServerStatus.OPERATIONAL
                    }
                }

                context("매일 정해진 시각에 꺼졌다가 다시 켜졌을 때") {
                    it("꺼진 시간은 결과에서 빼고 켜진 시간은 정상으로 계산해야 한다") {
                        // Given
                        val midnight = from.toLocalDate().atStartOfDay()
                        val events =
                            listOf(
                                event(ServerLifecycleEventType.STOPPED, midnight.plusHours(2).plusSeconds(20)),
                                event(ServerLifecycleEventType.STARTED, midnight.plusHours(8).plusMinutes(2)),
                            )

                        // When
                        val result = HourlyServerStatusCalculator.calculate(midnight, midnight.plusHours(9), now, emptyList(), events)

                        // Then
                        result.map { it.hourStart.hour to it.status } shouldBe listOf(8 to ServerStatus.OPERATIONAL)
                    }
                }

                context("매일 꺼지는 시간 직전에 배포를 시작했을 때") {
                    it("꺼지는 시간은 배포 중으로 계산하지 않아야 한다") {
                        // Given
                        val midnight = from.toLocalDate().atStartOfDay()
                        val events =
                            listOf(
                                event(ServerLifecycleEventType.STOPPED, midnight.plusHours(1).plusMinutes(55)),
                                event(ServerLifecycleEventType.STARTED, midnight.plusHours(8).plusMinutes(2)),
                            )

                        // When
                        val result = HourlyServerStatusCalculator.calculate(midnight, midnight.plusHours(9), now, emptyList(), events)

                        // Then
                        result.map { it.hourStart.hour to it.status } shouldBe
                            listOf(1 to ServerStatus.DEPLOYING, 8 to ServerStatus.OPERATIONAL)
                    }
                }

                context("여러 시간과 여러 서버를 함께 계산할 때") {
                    it("서버와 시간마다 따로 계산해야 한다") {
                        // Given
                        val checks =
                            listOf(
                                check(ServerStatus.OPERATIONAL, 0, 40L, ServerType.OPENAPI),
                                check(ServerStatus.OUTAGE, 61, null, ServerType.OPENAPI),
                                check(ServerStatus.OPERATIONAL, 0, 30L, ServerType.WEB),
                            )

                        // When
                        val result = HourlyServerStatusCalculator.calculate(from, from.plusHours(2), now, checks, emptyList())

                        // Then
                        result shouldHaveSize 3
                        result.single { it.serverType == ServerType.OPENAPI && it.hourStart == from }.status shouldBe
                            ServerStatus.OPERATIONAL
                        result.single { it.serverType == ServerType.OPENAPI && it.hourStart == to }.status shouldBe ServerStatus.OUTAGE
                        result.single { it.serverType == ServerType.WEB }.status shouldBe ServerStatus.OPERATIONAL
                    }
                }
            }
        }
    })
