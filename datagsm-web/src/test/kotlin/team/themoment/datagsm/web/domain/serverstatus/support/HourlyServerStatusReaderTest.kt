package team.themoment.datagsm.web.domain.serverstatus.support

import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import team.themoment.datagsm.common.domain.serverstatus.entity.ServerStatusHourlyJpaEntity
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerStatus
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerType
import team.themoment.datagsm.common.domain.serverstatus.repository.ServerStatusHourlyJpaRepository
import team.themoment.datagsm.web.domain.serverstatus.dto.internal.HourlyServerStatus
import java.time.LocalDateTime

class HourlyServerStatusReaderTest :
    DescribeSpec({

        lateinit var serverStatusHourlyJpaRepository: ServerStatusHourlyJpaRepository
        lateinit var hourlyServerStatusAggregator: HourlyServerStatusAggregator
        lateinit var hourlyServerStatusReader: HourlyServerStatusReader

        val now = LocalDateTime.of(2026, 12, 5, 15, 30)
        val dayStart = LocalDateTime.of(2026, 12, 5, 0, 0)

        beforeEach {
            serverStatusHourlyJpaRepository = mockk()
            hourlyServerStatusAggregator = mockk()
            hourlyServerStatusReader = HourlyServerStatusReader(serverStatusHourlyJpaRepository, hourlyServerStatusAggregator)
        }

        describe("HourlyServerStatusReader 클래스의") {
            describe("read 메서드는") {
                context("현재 시간이 포함된 구간을 읽을 때") {
                    val stored =
                        ServerStatusHourlyJpaEntity().apply {
                            serverType = ServerType.OPENAPI
                            hourStart = dayStart.plusHours(13)
                            status = ServerStatus.OPERATIONAL
                            totalCount = 60
                            successCount = 60
                            avgResponseTimeMs = 40L
                        }
                    val live = HourlyServerStatus(ServerType.OPENAPI, dayStart.plusHours(15), ServerStatus.OUTAGE, 30, 0, null)

                    beforeEach {
                        every { serverStatusHourlyJpaRepository.findAllHourStartBetween(dayStart, dayStart.plusHours(14)) } returns
                            listOf(stored)
                        every { hourlyServerStatusAggregator.aggregate(dayStart.plusHours(14), dayStart.plusHours(16), now) } returns
                            listOf(live)
                    }

                    it("직전 시간 전까지는 저장된 집계를, 직전 시간과 현재 시간은 원본에서 계산한 값을 돌려줘야 한다") {
                        // When
                        val result = hourlyServerStatusReader.read(dayStart, dayStart.plusDays(1), now)

                        // Then
                        result shouldBe listOf(HourlyServerStatus.from(stored), live)
                    }
                }

                context("지난 날짜만 읽을 때") {
                    val yesterday = dayStart.minusDays(1)

                    beforeEach {
                        every { serverStatusHourlyJpaRepository.findAllHourStartBetween(yesterday, dayStart) } returns emptyList()
                    }

                    it("원본에서 다시 계산하지 않아야 한다") {
                        // When
                        hourlyServerStatusReader.read(yesterday, dayStart, now)

                        // Then
                        verify(exactly = 0) { hourlyServerStatusAggregator.aggregate(any(), any(), any()) }
                    }
                }
            }
        }
    })
