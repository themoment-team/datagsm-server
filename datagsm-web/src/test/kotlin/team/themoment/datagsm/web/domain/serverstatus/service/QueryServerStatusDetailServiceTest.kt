package team.themoment.datagsm.web.domain.serverstatus.service

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import team.themoment.datagsm.common.domain.serverstatus.entity.ServerStatusChangeJpaEntity
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerStatus
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerType
import team.themoment.datagsm.common.domain.serverstatus.repository.ServerStatusChangeJpaRepository
import team.themoment.datagsm.web.domain.serverstatus.dto.internal.HourlyServerStatus
import team.themoment.datagsm.web.domain.serverstatus.service.impl.QueryServerStatusDetailServiceImpl
import team.themoment.datagsm.web.domain.serverstatus.support.HourlyServerStatusReader
import team.themoment.sdk.exception.ExpectedException
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class QueryServerStatusDetailServiceTest :
    DescribeSpec({

        lateinit var hourlyServerStatusReader: HourlyServerStatusReader
        lateinit var serverStatusChangeJpaRepository: ServerStatusChangeJpaRepository
        lateinit var queryServerStatusDetailService: QueryServerStatusDetailService

        val clock = Clock.fixed(Instant.parse("2026-12-05T06:30:00Z"), ZoneId.of("Asia/Seoul"))
        val now = LocalDateTime.of(2026, 12, 5, 15, 30)
        val today = LocalDate.of(2026, 12, 5)

        beforeEach {
            hourlyServerStatusReader = mockk()
            serverStatusChangeJpaRepository = mockk()
            queryServerStatusDetailService =
                QueryServerStatusDetailServiceImpl(hourlyServerStatusReader, serverStatusChangeJpaRepository, clock)
        }

        describe("QueryServerStatusDetailService 클래스의") {
            describe("execute 메서드는") {
                context("최근 90일 밖의 날짜를 조회할 때") {
                    it("ExpectedException이 발생해야 한다") {
                        listOf(today.plusDays(1), today.minusDays(90)).forEach { date ->
                            val ex = shouldThrow<ExpectedException> { queryServerStatusDetailService.execute(date) }
                            ex.message shouldBe "조회할 수 없는 날짜입니다."
                        }
                    }
                }

                context("오늘 날짜를 조회할 때") {
                    val from = today.atStartOfDay()

                    beforeEach {
                        every { hourlyServerStatusReader.read(from, from.plusDays(1), now) } returns
                            listOf(
                                HourlyServerStatus(ServerType.OPENAPI, from.plusHours(14), ServerStatus.OUTAGE, 60, 22, 49L),
                                HourlyServerStatus(ServerType.OPENAPI, from.plusHours(15), ServerStatus.OPERATIONAL, 30, 30, 45L),
                            )
                        every { serverStatusChangeJpaRepository.findAllChangedBetween(from, from.plusDays(1)) } returns
                            listOf(
                                ServerStatusChangeJpaEntity().apply {
                                    serverType = ServerType.OPENAPI
                                    previousStatus = ServerStatus.OPERATIONAL
                                    currentStatus = ServerStatus.OUTAGE
                                    changedAt = from.plusHours(14).plusMinutes(2)
                                },
                            )
                    }

                    it("서버마다 24시간 상태를 채우고 기록이 없는 시간은 NO_DATA로 돌려줘야 한다") {
                        // When
                        val result = queryServerStatusDetailService.execute(today)

                        // Then
                        result.servers shouldHaveSize ServerType.entries.size
                        val openapi = result.servers.single { it.serverType == ServerType.OPENAPI }
                        openapi.status shouldBe ServerStatus.OUTAGE
                        openapi.uptime shouldBe 57.78
                        openapi.hours shouldHaveSize 24
                        openapi.hours[14].status shouldBe ServerStatus.OUTAGE
                        openapi.hours[14].uptime shouldBe 36.67
                        openapi.hours[14].averageResponseTimeMs shouldBe 49L
                        openapi.hours[13].status shouldBe ServerStatus.NO_DATA
                        openapi.hours[13].uptime shouldBe null
                        openapi.changes shouldHaveSize 1
                        openapi.changes.first().currentStatus shouldBe ServerStatus.OUTAGE

                        val web = result.servers.single { it.serverType == ServerType.WEB }
                        web.status shouldBe ServerStatus.NO_DATA
                        web.changes shouldHaveSize 0
                    }
                }
            }
        }
    })
