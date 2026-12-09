package team.themoment.datagsm.web.domain.serverstatus.service

import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import team.themoment.datagsm.common.domain.serverstatus.entity.ServerStatusHourlyJpaEntity
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerStatus
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerType
import team.themoment.datagsm.common.domain.serverstatus.repository.ServerStatusHourlyJpaRepository
import team.themoment.datagsm.web.domain.serverstatus.dto.internal.HourlyServerStatus
import team.themoment.datagsm.web.domain.serverstatus.service.impl.AggregateServerStatusServiceImpl
import team.themoment.datagsm.web.domain.serverstatus.support.HourlyServerStatusAggregator
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

class AggregateServerStatusServiceTest :
    DescribeSpec({

        lateinit var hourlyServerStatusAggregator: HourlyServerStatusAggregator
        lateinit var serverStatusHourlyJpaRepository: ServerStatusHourlyJpaRepository
        lateinit var aggregateServerStatusService: AggregateServerStatusService

        val clock = Clock.fixed(Instant.parse("2026-12-05T06:05:00Z"), ZoneId.of("Asia/Seoul"))
        val now = LocalDateTime.of(2026, 12, 5, 15, 5)
        val to = LocalDateTime.of(2026, 12, 5, 15, 0)
        val from = to.minusHours(24)

        beforeEach {
            hourlyServerStatusAggregator = mockk()
            serverStatusHourlyJpaRepository = mockk()
            aggregateServerStatusService =
                AggregateServerStatusServiceImpl(hourlyServerStatusAggregator, serverStatusHourlyJpaRepository, clock)
        }

        describe("AggregateServerStatusService 클래스의") {
            describe("execute 메서드는") {
                context("이미 저장된 시간과 새 시간이 함께 집계될 때") {
                    val existing =
                        ServerStatusHourlyJpaEntity().apply {
                            id = 1L
                            serverType = ServerType.OPENAPI
                            hourStart = to.minusHours(2)
                            status = ServerStatus.OPERATIONAL
                            totalCount = 30
                            successCount = 30
                        }

                    beforeEach {
                        every { hourlyServerStatusAggregator.aggregate(from, to, now) } returns
                            listOf(
                                HourlyServerStatus(ServerType.OPENAPI, to.minusHours(2), ServerStatus.OUTAGE, 60, 50, 45L),
                                HourlyServerStatus(ServerType.OPENAPI, to.minusHours(1), ServerStatus.OPERATIONAL, 60, 60, 40L),
                            )
                        every { serverStatusHourlyJpaRepository.findAllHourStartBetween(from, to) } returns listOf(existing)
                    }

                    it("기존 행은 갱신하고 새 시간은 추가해야 한다") {
                        // Given
                        val savedSlot = slot<List<ServerStatusHourlyJpaEntity>>()
                        every { serverStatusHourlyJpaRepository.saveAll(capture(savedSlot)) } answers { firstArg() }

                        // When
                        aggregateServerStatusService.execute()

                        // Then
                        val saved = savedSlot.captured
                        saved shouldHaveSize 2
                        saved[0].id shouldBe 1L
                        saved[0].status shouldBe ServerStatus.OUTAGE
                        saved[0].totalCount shouldBe 60
                        saved[0].successCount shouldBe 50
                        saved[1].id shouldBe null
                        saved[1].hourStart shouldBe to.minusHours(1)
                        saved[1].avgResponseTimeMs shouldBe 40L
                    }
                }
            }
        }
    })
