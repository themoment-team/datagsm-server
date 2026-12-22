package team.themoment.datagsm.web.domain.serverstatus.service

import io.kotest.core.spec.style.DescribeSpec
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import team.themoment.datagsm.common.domain.serverstatus.entity.ServerLifecycleEventJpaEntity
import team.themoment.datagsm.common.domain.serverstatus.entity.ServerStatusChangeJpaEntity
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerType
import team.themoment.datagsm.common.domain.serverstatus.repository.ServerHealthCheckJpaRepository
import team.themoment.datagsm.common.domain.serverstatus.repository.ServerLifecycleEventJpaRepository
import team.themoment.datagsm.common.domain.serverstatus.repository.ServerStatusChangeJpaRepository
import team.themoment.datagsm.common.domain.serverstatus.repository.ServerStatusHourlyJpaRepository
import team.themoment.datagsm.web.domain.serverstatus.service.impl.CleanupServerStatusServiceImpl
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

class CleanupServerStatusServiceTest :
    DescribeSpec({

        lateinit var serverHealthCheckJpaRepository: ServerHealthCheckJpaRepository
        lateinit var serverStatusHourlyJpaRepository: ServerStatusHourlyJpaRepository
        lateinit var serverLifecycleEventJpaRepository: ServerLifecycleEventJpaRepository
        lateinit var serverStatusChangeJpaRepository: ServerStatusChangeJpaRepository
        lateinit var cleanupServerStatusService: CleanupServerStatusService

        val clock = Clock.fixed(Instant.parse("2026-12-05T08:40:00+09:00"), ZoneId.of("Asia/Seoul"))
        val now = LocalDateTime.of(2026, 12, 5, 8, 40)
        val historyCutoff = now.minusDays(90)

        beforeEach {
            serverHealthCheckJpaRepository = mockk()
            serverStatusHourlyJpaRepository = mockk()
            serverLifecycleEventJpaRepository = mockk()
            serverStatusChangeJpaRepository = mockk()
            cleanupServerStatusService =
                CleanupServerStatusServiceImpl(
                    serverHealthCheckJpaRepository,
                    serverStatusHourlyJpaRepository,
                    serverLifecycleEventJpaRepository,
                    serverStatusChangeJpaRepository,
                    clock,
                )
            every { serverHealthCheckJpaRepository.deleteAllCheckedBefore(any()) } returns 0
            every { serverStatusHourlyJpaRepository.deleteAllHourStartBefore(any()) } returns 0
            every { serverLifecycleEventJpaRepository.findTopByServerTypeOrderByOccurredAtDescIdDesc(any()) } returns null
            every { serverLifecycleEventJpaRepository.deleteAllOccurredBefore(any()) } returns 0
            every { serverLifecycleEventJpaRepository.deleteAllOccurredBeforeExcept(any(), any()) } returns 0
            every { serverStatusChangeJpaRepository.findTopByServerTypeOrderByChangedAtDescIdDesc(any()) } returns null
            every { serverStatusChangeJpaRepository.deleteAllChangedBefore(any()) } returns 0
            every { serverStatusChangeJpaRepository.deleteAllChangedBeforeExcept(any(), any()) } returns 0
        }

        describe("CleanupServerStatusService 클래스의") {
            describe("execute 메서드는") {
                context("일부 서버에만 시작·종료와 상태 변경 기록이 있을 때") {
                    beforeEach {
                        every {
                            serverLifecycleEventJpaRepository.findTopByServerTypeOrderByOccurredAtDescIdDesc(ServerType.WEB)
                        } returns ServerLifecycleEventJpaEntity().apply { id = 1L }
                        every {
                            serverLifecycleEventJpaRepository.findTopByServerTypeOrderByOccurredAtDescIdDesc(ServerType.OPENAPI)
                        } returns ServerLifecycleEventJpaEntity().apply { id = 2L }
                        every {
                            serverStatusChangeJpaRepository.findTopByServerTypeOrderByChangedAtDescIdDesc(ServerType.OPENAPI)
                        } returns ServerStatusChangeJpaEntity().apply { id = 3L }
                    }

                    it("서버별 마지막 기록은 남기고 90일이 지난 기록을 삭제해야 한다") {
                        // When
                        cleanupServerStatusService.execute()

                        // Then
                        verify(exactly = 1) {
                            serverLifecycleEventJpaRepository.deleteAllOccurredBeforeExcept(historyCutoff, listOf(1L, 2L))
                        }
                        verify(exactly = 1) {
                            serverStatusChangeJpaRepository.deleteAllChangedBeforeExcept(historyCutoff, listOf(3L))
                        }
                        verify(exactly = 0) { serverLifecycleEventJpaRepository.deleteAllOccurredBefore(any()) }
                        verify(exactly = 0) { serverStatusChangeJpaRepository.deleteAllChangedBefore(any()) }
                    }
                }

                context("시작·종료와 상태 변경 기록이 하나도 없을 때") {
                    it("확인 기록은 7일, 나머지는 90일을 기준으로 삭제해야 한다") {
                        // When
                        cleanupServerStatusService.execute()

                        // Then
                        verify(exactly = 1) { serverHealthCheckJpaRepository.deleteAllCheckedBefore(now.minusDays(7)) }
                        verify(exactly = 1) { serverStatusHourlyJpaRepository.deleteAllHourStartBefore(historyCutoff) }
                        verify(exactly = 1) { serverLifecycleEventJpaRepository.deleteAllOccurredBefore(historyCutoff) }
                        verify(exactly = 1) { serverStatusChangeJpaRepository.deleteAllChangedBefore(historyCutoff) }
                    }
                }
            }
        }
    })
