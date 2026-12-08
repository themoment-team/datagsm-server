package team.themoment.datagsm.common.domain.serverstatus.service

import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import team.themoment.datagsm.common.domain.serverstatus.entity.ServerHealthCheckJpaEntity
import team.themoment.datagsm.common.domain.serverstatus.entity.ServerLifecycleEventJpaEntity
import team.themoment.datagsm.common.domain.serverstatus.entity.ServerStatusChangeJpaEntity
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerLifecycleEventType
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerStatus
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerType
import team.themoment.datagsm.common.domain.serverstatus.repository.ServerHealthCheckJpaRepository
import team.themoment.datagsm.common.domain.serverstatus.repository.ServerLifecycleEventJpaRepository
import team.themoment.datagsm.common.domain.serverstatus.repository.ServerStatusChangeJpaRepository
import team.themoment.datagsm.common.domain.serverstatus.service.impl.ServerStatusRecorderImpl
import java.time.LocalDateTime

class ServerStatusRecorderTest :
    DescribeSpec({

        lateinit var serverHealthCheckJpaRepository: ServerHealthCheckJpaRepository
        lateinit var serverLifecycleEventJpaRepository: ServerLifecycleEventJpaRepository
        lateinit var serverStatusChangeJpaRepository: ServerStatusChangeJpaRepository
        lateinit var serverStatusRecorder: ServerStatusRecorder

        val checkedAt = LocalDateTime.of(2026, 12, 5, 14, 2)
        val finishedAt = checkedAt.plusSeconds(3)

        fun lifecycleEvent(
            eventType: ServerLifecycleEventType,
            occurredAt: LocalDateTime,
        ) = ServerLifecycleEventJpaEntity().apply {
            serverType = ServerType.OPENAPI
            this.eventType = eventType
            this.occurredAt = occurredAt
        }

        fun statusChange(
            status: ServerStatus,
            changedAt: LocalDateTime,
        ) = ServerStatusChangeJpaEntity().apply {
            serverType = ServerType.OPENAPI
            currentStatus = status
            this.changedAt = changedAt
        }

        beforeEach {
            serverHealthCheckJpaRepository = mockk()
            serverLifecycleEventJpaRepository = mockk()
            serverStatusChangeJpaRepository = mockk()
            serverStatusRecorder =
                ServerStatusRecorderImpl(
                    serverHealthCheckJpaRepository,
                    serverLifecycleEventJpaRepository,
                    serverStatusChangeJpaRepository,
                )
            every { serverHealthCheckJpaRepository.save(any()) } answers { firstArg() }
            every { serverLifecycleEventJpaRepository.save(any()) } answers { firstArg() }
            every { serverStatusChangeJpaRepository.save(any()) } answers { firstArg() }
            every {
                serverLifecycleEventJpaRepository.findTopByServerTypeAndOccurredAtLessThanEqualOrderByOccurredAtDescIdDesc(any(), any())
            } returns null
            every {
                serverLifecycleEventJpaRepository.existsByServerTypeAndEventTypeAndOccurredAtBetween(any(), any(), any(), any())
            } returns false
        }

        describe("ServerStatusRecorder 클래스의") {
            describe("recordHealthCheck 메서드는") {
                context("health 응답이 성공했고 이전 상태 변경 기록이 없을 때") {
                    beforeEach {
                        every { serverStatusChangeJpaRepository.findTopByServerTypeOrderByChangedAtDescIdDesc(ServerType.OPENAPI) } returns
                            null
                    }

                    it("정상 상태와 응답 시간을 저장하고 첫 상태 변경을 기록해야 한다") {
                        // Given
                        val checkSlot = slot<ServerHealthCheckJpaEntity>()
                        val changeSlot = slot<ServerStatusChangeJpaEntity>()
                        every { serverHealthCheckJpaRepository.save(capture(checkSlot)) } answers { firstArg() }
                        every { serverStatusChangeJpaRepository.save(capture(changeSlot)) } answers { firstArg() }

                        // When
                        serverStatusRecorder.recordHealthCheck(ServerType.OPENAPI, true, 45L, checkedAt, finishedAt)

                        // Then
                        checkSlot.captured.status shouldBe ServerStatus.OPERATIONAL
                        checkSlot.captured.responseTimeMs shouldBe 45L
                        changeSlot.captured.previousStatus shouldBe null
                        changeSlot.captured.currentStatus shouldBe ServerStatus.OPERATIONAL
                        changeSlot.captured.changedAt shouldBe checkedAt
                    }
                }

                context("health 응답이 실패했고 마지막 시작·종료 기록이 정상 종료일 때") {
                    beforeEach {
                        every {
                            serverLifecycleEventJpaRepository.findTopByServerTypeAndOccurredAtLessThanEqualOrderByOccurredAtDescIdDesc(
                                ServerType.OPENAPI,
                                checkedAt,
                            )
                        } returns lifecycleEvent(ServerLifecycleEventType.STOPPED, checkedAt.minusMinutes(1))
                        every {
                            serverStatusChangeJpaRepository.findTopByServerTypeOrderByChangedAtDescIdDesc(ServerType.OPENAPI)
                        } returns statusChange(ServerStatus.OPERATIONAL, checkedAt.minusHours(1))
                    }

                    it("배포 중으로 저장하고 응답 시간은 남기지 않아야 한다") {
                        // Given
                        val checkSlot = slot<ServerHealthCheckJpaEntity>()
                        val changeSlot = slot<ServerStatusChangeJpaEntity>()
                        every { serverHealthCheckJpaRepository.save(capture(checkSlot)) } answers { firstArg() }
                        every { serverStatusChangeJpaRepository.save(capture(changeSlot)) } answers { firstArg() }

                        // When
                        serverStatusRecorder.recordHealthCheck(ServerType.OPENAPI, false, 3000L, checkedAt, finishedAt)

                        // Then
                        checkSlot.captured.status shouldBe ServerStatus.DEPLOYING
                        checkSlot.captured.responseTimeMs shouldBe null
                        changeSlot.captured.previousStatus shouldBe ServerStatus.OPERATIONAL
                        changeSlot.captured.currentStatus shouldBe ServerStatus.DEPLOYING
                    }
                }

                context("확인 도중 정상 종료 기록이 남고 health 응답이 실패했을 때") {
                    beforeEach {
                        every {
                            serverLifecycleEventJpaRepository.findTopByServerTypeAndOccurredAtLessThanEqualOrderByOccurredAtDescIdDesc(
                                ServerType.OPENAPI,
                                checkedAt,
                            )
                        } returns lifecycleEvent(ServerLifecycleEventType.STARTED, checkedAt.minusDays(1))
                        every {
                            serverLifecycleEventJpaRepository.existsByServerTypeAndEventTypeAndOccurredAtBetween(
                                ServerType.OPENAPI,
                                ServerLifecycleEventType.STOPPED,
                                checkedAt,
                                finishedAt,
                            )
                        } returns true
                        every {
                            serverStatusChangeJpaRepository.findTopByServerTypeOrderByChangedAtDescIdDesc(ServerType.OPENAPI)
                        } returns statusChange(ServerStatus.DEPLOYING, checkedAt.plusSeconds(1))
                    }

                    it("확인 기록을 배포 중으로 저장해야 한다") {
                        // Given
                        val checkSlot = slot<ServerHealthCheckJpaEntity>()
                        every { serverHealthCheckJpaRepository.save(capture(checkSlot)) } answers { firstArg() }

                        // When
                        serverStatusRecorder.recordHealthCheck(ServerType.OPENAPI, false, 3000L, checkedAt, finishedAt)

                        // Then
                        checkSlot.captured.status shouldBe ServerStatus.DEPLOYING
                        checkSlot.captured.checkedAt shouldBe checkedAt
                        verify(exactly = 0) { serverStatusChangeJpaRepository.save(any()) }
                    }
                }

                context("정상 종료된 서버를 확인하는 도중 시작 기록이 남고 health 응답이 실패했을 때") {
                    beforeEach {
                        every {
                            serverLifecycleEventJpaRepository.findTopByServerTypeAndOccurredAtLessThanEqualOrderByOccurredAtDescIdDesc(
                                ServerType.OPENAPI,
                                checkedAt,
                            )
                        } returns lifecycleEvent(ServerLifecycleEventType.STOPPED, checkedAt.minusMinutes(1))
                        every {
                            serverLifecycleEventJpaRepository.findTopByServerTypeAndOccurredAtLessThanEqualOrderByOccurredAtDescIdDesc(
                                ServerType.OPENAPI,
                                finishedAt,
                            )
                        } returns lifecycleEvent(ServerLifecycleEventType.STARTED, checkedAt.plusSeconds(1))
                        every {
                            serverLifecycleEventJpaRepository.existsByServerTypeAndEventTypeAndOccurredAtBetween(
                                ServerType.OPENAPI,
                                ServerLifecycleEventType.STOPPED,
                                checkedAt,
                                finishedAt,
                            )
                        } returns false
                        every {
                            serverStatusChangeJpaRepository.findTopByServerTypeOrderByChangedAtDescIdDesc(ServerType.OPENAPI)
                        } returns statusChange(ServerStatus.OPERATIONAL, checkedAt.plusSeconds(1))
                    }

                    it("확인을 시작할 때 종료 상태였으므로 배포 중으로 저장해야 한다") {
                        // Given
                        val checkSlot = slot<ServerHealthCheckJpaEntity>()
                        every { serverHealthCheckJpaRepository.save(capture(checkSlot)) } answers { firstArg() }

                        // When
                        serverStatusRecorder.recordHealthCheck(ServerType.OPENAPI, false, 3000L, checkedAt, finishedAt)

                        // Then
                        checkSlot.captured.status shouldBe ServerStatus.DEPLOYING
                        checkSlot.captured.checkedAt shouldBe checkedAt
                        verify(exactly = 0) { serverStatusChangeJpaRepository.save(any()) }
                    }
                }

                context("확인 전 마지막 기록이 시작이고 확인 도중 정상 종료 기록도 없이 health 응답이 실패했을 때") {
                    beforeEach {
                        every {
                            serverLifecycleEventJpaRepository.findTopByServerTypeAndOccurredAtLessThanEqualOrderByOccurredAtDescIdDesc(
                                ServerType.OPENAPI,
                                checkedAt,
                            )
                        } returns lifecycleEvent(ServerLifecycleEventType.STARTED, checkedAt.minusDays(1))
                        every {
                            serverStatusChangeJpaRepository.findTopByServerTypeOrderByChangedAtDescIdDesc(ServerType.OPENAPI)
                        } returns statusChange(ServerStatus.OPERATIONAL, checkedAt.minusHours(1))
                    }

                    it("장애로 저장하고 상태 변경을 기록해야 한다") {
                        // Given
                        val checkSlot = slot<ServerHealthCheckJpaEntity>()
                        val changeSlot = slot<ServerStatusChangeJpaEntity>()
                        every { serverHealthCheckJpaRepository.save(capture(checkSlot)) } answers { firstArg() }
                        every { serverStatusChangeJpaRepository.save(capture(changeSlot)) } answers { firstArg() }

                        // When
                        serverStatusRecorder.recordHealthCheck(ServerType.OPENAPI, false, 3000L, checkedAt, finishedAt)

                        // Then
                        checkSlot.captured.status shouldBe ServerStatus.OUTAGE
                        changeSlot.captured.currentStatus shouldBe ServerStatus.OUTAGE
                    }
                }

                context("매일 꺼지는 시간에 종료된 서버가 그 시간 동안 응답하지 않을 때") {
                    val downtimeCheckedAt = LocalDateTime.of(2026, 12, 5, 5, 0)

                    beforeEach {
                        every {
                            serverLifecycleEventJpaRepository.findTopByServerTypeAndOccurredAtLessThanEqualOrderByOccurredAtDescIdDesc(
                                ServerType.OPENAPI,
                                downtimeCheckedAt,
                            )
                        } returns lifecycleEvent(ServerLifecycleEventType.STOPPED, LocalDateTime.of(2026, 12, 5, 2, 0))
                        every {
                            serverStatusChangeJpaRepository.findTopByServerTypeOrderByChangedAtDescIdDesc(ServerType.OPENAPI)
                        } returns statusChange(ServerStatus.OPERATIONAL, downtimeCheckedAt.minusDays(1))
                    }

                    it("아무것도 기록하지 않아야 한다") {
                        // When
                        serverStatusRecorder.recordHealthCheck(
                            ServerType.OPENAPI,
                            false,
                            3000L,
                            downtimeCheckedAt,
                            downtimeCheckedAt.plusSeconds(3),
                        )

                        // Then
                        verify(exactly = 0) { serverHealthCheckJpaRepository.save(any()) }
                        verify(exactly = 0) { serverStatusChangeJpaRepository.save(any()) }
                    }
                }

                context("매일 꺼지는 시간에 종료된 서버가 켜질 시간이 지나도 응답하지 않을 때") {
                    val downtimeCheckedAt = LocalDateTime.of(2026, 12, 5, 8, 10)

                    beforeEach {
                        every {
                            serverLifecycleEventJpaRepository.findTopByServerTypeAndOccurredAtLessThanEqualOrderByOccurredAtDescIdDesc(
                                ServerType.OPENAPI,
                                downtimeCheckedAt,
                            )
                        } returns lifecycleEvent(ServerLifecycleEventType.STOPPED, LocalDateTime.of(2026, 12, 5, 2, 0))
                        every {
                            serverStatusChangeJpaRepository.findTopByServerTypeOrderByChangedAtDescIdDesc(ServerType.OPENAPI)
                        } returns statusChange(ServerStatus.OPERATIONAL, downtimeCheckedAt.minusDays(1))
                    }

                    it("장애로 기록해야 한다") {
                        // Given
                        val checkSlot = slot<ServerHealthCheckJpaEntity>()
                        every { serverHealthCheckJpaRepository.save(capture(checkSlot)) } answers { firstArg() }

                        // When
                        serverStatusRecorder.recordHealthCheck(
                            ServerType.OPENAPI,
                            false,
                            3000L,
                            downtimeCheckedAt,
                            downtimeCheckedAt.plusSeconds(3),
                        )

                        // Then
                        checkSlot.captured.status shouldBe ServerStatus.OUTAGE
                    }
                }

                context("매일 꺼지는 시간이지만 종료 기록 없이 응답하지 않을 때") {
                    val downtimeCheckedAt = LocalDateTime.of(2026, 12, 5, 5, 0)

                    beforeEach {
                        every {
                            serverLifecycleEventJpaRepository.findTopByServerTypeAndOccurredAtLessThanEqualOrderByOccurredAtDescIdDesc(
                                ServerType.OPENAPI,
                                downtimeCheckedAt,
                            )
                        } returns lifecycleEvent(ServerLifecycleEventType.STARTED, LocalDateTime.of(2026, 12, 4, 8, 2))
                        every {
                            serverStatusChangeJpaRepository.findTopByServerTypeOrderByChangedAtDescIdDesc(ServerType.OPENAPI)
                        } returns statusChange(ServerStatus.OPERATIONAL, downtimeCheckedAt.minusDays(1))
                    }

                    it("장애로 기록해야 한다") {
                        // Given
                        val checkSlot = slot<ServerHealthCheckJpaEntity>()
                        every { serverHealthCheckJpaRepository.save(capture(checkSlot)) } answers { firstArg() }

                        // When
                        serverStatusRecorder.recordHealthCheck(
                            ServerType.OPENAPI,
                            false,
                            3000L,
                            downtimeCheckedAt,
                            downtimeCheckedAt.plusSeconds(3),
                        )

                        // Then
                        checkSlot.captured.status shouldBe ServerStatus.OUTAGE
                    }
                }

                context("정상 종료 뒤 시작 기록 없이 1분이 지나 health 응답이 성공했을 때") {
                    beforeEach {
                        every {
                            serverLifecycleEventJpaRepository.findTopByServerTypeAndOccurredAtLessThanEqualOrderByOccurredAtDescIdDesc(
                                ServerType.OPENAPI,
                                checkedAt,
                            )
                        } returns lifecycleEvent(ServerLifecycleEventType.STOPPED, checkedAt.minusMinutes(1))
                        every {
                            serverStatusChangeJpaRepository.findTopByServerTypeOrderByChangedAtDescIdDesc(ServerType.OPENAPI)
                        } returns statusChange(ServerStatus.DEPLOYING, checkedAt.minusMinutes(1))
                    }

                    it("유실된 시작 기록을 확인 시각으로 남겨 배포 중을 끝내야 한다") {
                        // Given
                        val eventSlot = slot<ServerLifecycleEventJpaEntity>()
                        every { serverLifecycleEventJpaRepository.save(capture(eventSlot)) } answers { firstArg() }

                        // When
                        serverStatusRecorder.recordHealthCheck(ServerType.OPENAPI, true, 45L, checkedAt, finishedAt)

                        // Then
                        eventSlot.captured.serverType shouldBe ServerType.OPENAPI
                        eventSlot.captured.eventType shouldBe ServerLifecycleEventType.STARTED
                        eventSlot.captured.occurredAt shouldBe checkedAt
                        verify(exactly = 1) {
                            serverStatusChangeJpaRepository.save(match { it.currentStatus == ServerStatus.OPERATIONAL })
                        }
                    }
                }

                context("정상 종료 뒤 배포 제한 시간이 지나도 health 응답이 실패할 때") {
                    beforeEach {
                        every {
                            serverStatusChangeJpaRepository.findTopByServerTypeOrderByChangedAtDescIdDesc(ServerType.OPENAPI)
                        } returns statusChange(ServerStatus.DEPLOYING, checkedAt.minusMinutes(10))
                    }

                    it("제한 시간 전에는 배포 중, 그 뒤에는 장애로 기록해야 한다") {
                        listOf(9L to ServerStatus.DEPLOYING, 10L to ServerStatus.OUTAGE).forEach { (minutes, expected) ->
                            // Given
                            val checkSlot = slot<ServerHealthCheckJpaEntity>()
                            every { serverHealthCheckJpaRepository.save(capture(checkSlot)) } answers { firstArg() }
                            every {
                                serverLifecycleEventJpaRepository.findTopByServerTypeAndOccurredAtLessThanEqualOrderByOccurredAtDescIdDesc(
                                    ServerType.OPENAPI,
                                    checkedAt,
                                )
                            } returns lifecycleEvent(ServerLifecycleEventType.STOPPED, checkedAt.minusMinutes(minutes))

                            // When
                            serverStatusRecorder.recordHealthCheck(ServerType.OPENAPI, false, 3000L, checkedAt, finishedAt)

                            // Then
                            checkSlot.captured.status shouldBe expected
                        }
                        verify(exactly = 1) {
                            serverStatusChangeJpaRepository.save(match { it.currentStatus == ServerStatus.OUTAGE })
                        }
                    }
                }

                context("정상 종료 직후 health 응답이 성공했을 때") {
                    beforeEach {
                        every {
                            serverLifecycleEventJpaRepository.findTopByServerTypeAndOccurredAtLessThanEqualOrderByOccurredAtDescIdDesc(
                                ServerType.OPENAPI,
                                checkedAt,
                            )
                        } returns lifecycleEvent(ServerLifecycleEventType.STOPPED, checkedAt.minusSeconds(59))
                        every {
                            serverStatusChangeJpaRepository.findTopByServerTypeOrderByChangedAtDescIdDesc(ServerType.OPENAPI)
                        } returns statusChange(ServerStatus.DEPLOYING, checkedAt.minusSeconds(59))
                    }

                    it("꺼지는 중인 서버의 응답일 수 있으므로 확인 기록만 저장하고 시작 기록과 상태 변경은 남기지 않아야 한다") {
                        // When
                        serverStatusRecorder.recordHealthCheck(ServerType.OPENAPI, true, 45L, checkedAt, finishedAt)

                        // Then
                        verify(exactly = 1) { serverHealthCheckJpaRepository.save(any()) }
                        verify(exactly = 0) { serverLifecycleEventJpaRepository.save(any()) }
                        verify(exactly = 0) { serverStatusChangeJpaRepository.save(any()) }
                    }
                }

                context("마지막 기록이 시작이고 health 응답이 성공했을 때") {
                    beforeEach {
                        every {
                            serverLifecycleEventJpaRepository.findTopByServerTypeAndOccurredAtLessThanEqualOrderByOccurredAtDescIdDesc(
                                ServerType.OPENAPI,
                                checkedAt,
                            )
                        } returns lifecycleEvent(ServerLifecycleEventType.STARTED, checkedAt.minusDays(1))
                        every {
                            serverStatusChangeJpaRepository.findTopByServerTypeOrderByChangedAtDescIdDesc(ServerType.OPENAPI)
                        } returns statusChange(ServerStatus.OPERATIONAL, checkedAt.minusHours(1))
                    }

                    it("시작 기록을 중복으로 남기지 않아야 한다") {
                        // When
                        serverStatusRecorder.recordHealthCheck(ServerType.OPENAPI, true, 45L, checkedAt, finishedAt)

                        // Then
                        verify(exactly = 0) { serverLifecycleEventJpaRepository.save(any()) }
                    }
                }

                context("마지막 상태 변경과 같은 상태일 때") {
                    beforeEach {
                        every {
                            serverStatusChangeJpaRepository.findTopByServerTypeOrderByChangedAtDescIdDesc(ServerType.OPENAPI)
                        } returns statusChange(ServerStatus.OPERATIONAL, checkedAt.minusHours(1))
                    }

                    it("확인 기록만 저장하고 상태 변경은 기록하지 않아야 한다") {
                        // When
                        serverStatusRecorder.recordHealthCheck(ServerType.OPENAPI, true, 45L, checkedAt, finishedAt)

                        // Then
                        verify(exactly = 1) { serverHealthCheckJpaRepository.save(any()) }
                        verify(exactly = 0) { serverStatusChangeJpaRepository.save(any()) }
                    }
                }

                context("확인을 시작한 뒤 더 최신 상태 변경이 기록됐을 때") {
                    beforeEach {
                        every {
                            serverLifecycleEventJpaRepository.findTopByServerTypeAndOccurredAtLessThanEqualOrderByOccurredAtDescIdDesc(
                                ServerType.OPENAPI,
                                checkedAt,
                            )
                        } returns null
                        every {
                            serverStatusChangeJpaRepository.findTopByServerTypeOrderByChangedAtDescIdDesc(ServerType.OPENAPI)
                        } returns statusChange(ServerStatus.OPERATIONAL, checkedAt.plusSeconds(1))
                    }

                    it("늦게 끝난 확인 결과로 상태 변경을 기록하지 않아야 한다") {
                        // When
                        serverStatusRecorder.recordHealthCheck(ServerType.OPENAPI, false, 3000L, checkedAt, finishedAt)

                        // Then
                        verify(exactly = 0) { serverStatusChangeJpaRepository.save(any()) }
                    }
                }
            }

            describe("recordLifecycleEvent 메서드는") {
                context("정상 종료 기록을 받으면") {
                    beforeEach {
                        every {
                            serverStatusChangeJpaRepository.findTopByServerTypeOrderByChangedAtDescIdDesc(ServerType.OPENAPI)
                        } returns statusChange(ServerStatus.OPERATIONAL, checkedAt.minusHours(1))
                    }

                    it("종료 기록을 저장하고 배포 중으로 상태 변경을 기록해야 한다") {
                        // Given
                        val eventSlot = slot<ServerLifecycleEventJpaEntity>()
                        val changeSlot = slot<ServerStatusChangeJpaEntity>()
                        every { serverLifecycleEventJpaRepository.save(capture(eventSlot)) } answers { firstArg() }
                        every { serverStatusChangeJpaRepository.save(capture(changeSlot)) } answers { firstArg() }

                        // When
                        serverStatusRecorder.recordLifecycleEvent(ServerType.OPENAPI, ServerLifecycleEventType.STOPPED, checkedAt)

                        // Then
                        eventSlot.captured.eventType shouldBe ServerLifecycleEventType.STOPPED
                        changeSlot.captured.previousStatus shouldBe ServerStatus.OPERATIONAL
                        changeSlot.captured.currentStatus shouldBe ServerStatus.DEPLOYING
                    }
                }

                context("매일 꺼지는 시간에 정상 종료 기록을 받으면") {
                    it("종료 기록만 저장하고 상태 변경은 기록하지 않아야 한다") {
                        // Given
                        val eventSlot = slot<ServerLifecycleEventJpaEntity>()
                        every { serverLifecycleEventJpaRepository.save(capture(eventSlot)) } answers { firstArg() }

                        // When
                        serverStatusRecorder.recordLifecycleEvent(
                            ServerType.OPENAPI,
                            ServerLifecycleEventType.STOPPED,
                            LocalDateTime.of(2026, 12, 5, 2, 0),
                        )

                        // Then
                        eventSlot.captured.eventType shouldBe ServerLifecycleEventType.STOPPED
                        verify(exactly = 0) { serverStatusChangeJpaRepository.save(any()) }
                    }
                }

                context("장애 중에 시작 기록을 받으면") {
                    beforeEach {
                        every {
                            serverStatusChangeJpaRepository.findTopByServerTypeOrderByChangedAtDescIdDesc(ServerType.OPENAPI)
                        } returns statusChange(ServerStatus.OUTAGE, checkedAt.minusMinutes(10))
                    }

                    it("정상으로 상태 변경을 기록해 장애를 끝내야 한다") {
                        // Given
                        val changeSlot = slot<ServerStatusChangeJpaEntity>()
                        every { serverStatusChangeJpaRepository.save(capture(changeSlot)) } answers { firstArg() }

                        // When
                        serverStatusRecorder.recordLifecycleEvent(ServerType.OPENAPI, ServerLifecycleEventType.STARTED, checkedAt)

                        // Then
                        changeSlot.captured.previousStatus shouldBe ServerStatus.OUTAGE
                        changeSlot.captured.currentStatus shouldBe ServerStatus.OPERATIONAL
                    }
                }
            }
        }
    })
