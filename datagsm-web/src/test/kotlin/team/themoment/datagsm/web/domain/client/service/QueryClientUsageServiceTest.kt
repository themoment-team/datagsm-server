package team.themoment.datagsm.web.domain.client.service

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.springframework.dao.DataAccessResourceFailureException
import org.springframework.http.HttpStatus
import team.themoment.datagsm.common.domain.account.entity.AccountJpaEntity
import team.themoment.datagsm.common.domain.client.entity.ClientJpaEntity
import team.themoment.datagsm.common.domain.client.repository.ClientJpaRepository
import team.themoment.datagsm.common.domain.client.repository.ClientUsageBucket
import team.themoment.datagsm.common.domain.client.repository.ClientUsageRedisRepository
import team.themoment.datagsm.web.domain.client.service.impl.QueryClientUsageServiceImpl
import team.themoment.datagsm.web.global.security.provider.CurrentUserProvider
import team.themoment.sdk.exception.ExpectedException
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.util.Optional

class QueryClientUsageServiceTest :
    DescribeSpec({
        val clientId = "client-a"
        val owner = AccountJpaEntity().apply { id = 1L }
        val client =
            ClientJpaEntity().apply {
                id = clientId
                account = owner
            }
        val to = Instant.parse("2026-12-14T01:23:00Z")
        val clock = Clock.fixed(to.plusSeconds(37), ZoneOffset.UTC)
        lateinit var repository: ClientUsageRedisRepository
        lateinit var currentUserProvider: CurrentUserProvider
        lateinit var service: QueryClientUsageService

        beforeEach {
            val clients = mockk<ClientJpaRepository>()
            every { clients.findById(clientId) } returns Optional.of(client)
            currentUserProvider = mockk()
            every { currentUserProvider.getCurrentAccount() } returns owner
            repository = mockk()
            service = QueryClientUsageServiceImpl(clients, currentUserProvider, repository, clock)
        }

        describe("QueryClientUsageService 클래스의") {
            describe("execute 메서드는") {
                context("클라이언트 소유자가 사용량을 조회하면") {
                    listOf(Triple("24h", 1L, 24), Triple("7d", 24L, 7), Triple("30d", 24L, 30)).forEach { (period, hours, count) ->
                        it("${period}의 구간 수와 경계 및 사용량 합계를 반환한다") {
                            // Given
                            val interval = Duration.ofHours(hours)
                            val from = to.minus(interval.multipliedBy(count.toLong()))
                            every { repository.read(clientId, from, interval, count) } returns
                                listOf(ClientUsageBucket(100, 2, 7200, true)) +
                                List(count - 1) { ClientUsageBucket(0, 0, null, false) }

                            // When
                            val result = service.execute(clientId, period)

                            // Then
                            result.series.size shouldBe count
                            result.series.first().from shouldBe from
                            result.series.first().to shouldBe from.plus(interval)
                            result.series.last().to shouldBe to
                            result.totalRequests shouldBe result.series.sumOf { it.totalRequests }
                            result.peakUsagePercent shouldBe 72.0
                            result.errorRatePercent shouldBe 2.0
                            result.hasFullCoverage shouldBe false
                        }
                    }
                }

                context("다른 사용자의 클라이언트를 조회하면") {
                    it("Redis를 읽기 전에 거절한다") {
                        // Given
                        every { currentUserProvider.getCurrentAccount() } returns AccountJpaEntity().apply { id = 2L }

                        // When
                        val exception = shouldThrow<ExpectedException> { service.execute(clientId, "24h") }

                        // Then
                        exception.statusCode shouldBe HttpStatus.FORBIDDEN
                        verify(exactly = 0) { repository.read(any(), any(), any(), any()) }
                    }
                }

                context("통계 저장소를 조회할 수 없으면") {
                    it("서비스 이용 불가 오류를 반환한다") {
                        // Given
                        every { repository.read(any(), any(), any(), any()) } throws DataAccessResourceFailureException("Redis")

                        // When
                        val exception = shouldThrow<ExpectedException> { service.execute(clientId, "24h") }

                        // Then
                        exception.statusCode shouldBe HttpStatus.SERVICE_UNAVAILABLE
                    }
                }
            }
        }
    })
