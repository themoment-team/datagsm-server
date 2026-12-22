package team.themoment.datagsm.web.domain.serverstatus.service

import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerStatus
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerType
import team.themoment.datagsm.web.domain.serverstatus.dto.internal.HourlyServerStatus
import team.themoment.datagsm.web.domain.serverstatus.service.impl.QueryDailyServerStatusServiceImpl
import team.themoment.datagsm.web.domain.serverstatus.support.HourlyServerStatusReader
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class QueryDailyServerStatusServiceTest :
    DescribeSpec({

        lateinit var hourlyServerStatusReader: HourlyServerStatusReader
        lateinit var queryDailyServerStatusService: QueryDailyServerStatusService

        val clock = Clock.fixed(Instant.parse("2026-12-05T06:30:00Z"), ZoneId.of("Asia/Seoul"))
        val now = LocalDateTime.of(2026, 12, 5, 15, 30)
        val today = LocalDate.of(2026, 12, 5)
        val startDate = today.minusDays(89)

        beforeEach {
            hourlyServerStatusReader = mockk()
            queryDailyServerStatusService = QueryDailyServerStatusServiceImpl(hourlyServerStatusReader, clock)
        }

        describe("QueryDailyServerStatusService 클래스의") {
            describe("execute 메서드는") {
                context("90일 안에 집계가 일부만 있을 때") {
                    val yesterday = today.minusDays(1).atStartOfDay()

                    beforeEach {
                        every { hourlyServerStatusReader.read(startDate.atStartOfDay(), today.plusDays(1).atStartOfDay(), now) } returns
                            listOf(
                                HourlyServerStatus(ServerType.OPENAPI, yesterday.plusHours(1), ServerStatus.OPERATIONAL, 60, 60, 40L),
                                HourlyServerStatus(ServerType.OPENAPI, yesterday.plusHours(2), ServerStatus.DEPLOYING, 60, 57, 40L),
                                HourlyServerStatus(ServerType.OPENAPI, yesterday.plusHours(3), ServerStatus.OUTAGE, 60, 30, 40L),
                                HourlyServerStatus(ServerType.OPENAPI, today.atStartOfDay(), ServerStatus.DEPLOYING, 60, 58, 40L),
                            )
                    }

                    it("서버마다 90일을 채우고 하루 상태는 가장 심각한 상태로 정해야 한다") {
                        // When
                        val result = queryDailyServerStatusService.execute()

                        // Then
                        result.startDate shouldBe startDate
                        result.endDate shouldBe today
                        result.servers shouldHaveSize ServerType.entries.size

                        val openapi = result.servers.single { it.serverType == ServerType.OPENAPI }
                        openapi.serverName shouldBe "OpenAPI"
                        openapi.days shouldHaveSize 90
                        openapi.days.first().date shouldBe startDate
                        openapi.days.first().status shouldBe ServerStatus.NO_DATA
                        openapi.days.first().uptime shouldBe null
                        openapi.days[88].status shouldBe ServerStatus.OUTAGE
                        openapi.days[88].uptime shouldBe 81.67
                        openapi.days[89].status shouldBe ServerStatus.DEPLOYING
                        openapi.uptime shouldBe 85.42

                        val web = result.servers.single { it.serverType == ServerType.WEB }
                        web.uptime shouldBe null
                        web.days.all { it.status == ServerStatus.NO_DATA } shouldBe true
                    }
                }
            }
        }
    })
