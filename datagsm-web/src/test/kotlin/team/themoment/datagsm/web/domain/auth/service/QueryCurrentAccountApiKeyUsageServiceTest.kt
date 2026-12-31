package team.themoment.datagsm.web.domain.auth.service

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.springframework.http.HttpStatus
import team.themoment.datagsm.common.domain.account.entity.AccountJpaEntity
import team.themoment.datagsm.common.domain.auth.entity.ApiKey
import team.themoment.datagsm.common.domain.auth.repository.ApiKeyJpaRepository
import team.themoment.datagsm.common.domain.client.repository.ClientUsageBucket
import team.themoment.datagsm.common.domain.client.repository.ClientUsageRedisRepository
import team.themoment.datagsm.common.domain.client.repository.UsageScope
import team.themoment.datagsm.web.domain.auth.service.impl.QueryCurrentAccountApiKeyUsageServiceImpl
import team.themoment.datagsm.web.global.security.provider.CurrentUserProvider
import team.themoment.sdk.exception.ExpectedException
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.util.Optional
import java.util.UUID

class QueryCurrentAccountApiKeyUsageServiceTest :
    DescribeSpec({
        val account = AccountJpaEntity().apply { id = 1L }
        val key = ApiKey().apply { id = 42L }
        val to = Instant.parse("2026-12-14T01:23:00Z")
        val clock = Clock.fixed(to.plusSeconds(37), ZoneOffset.UTC)
        val keys = mockk<ApiKeyJpaRepository>()
        val user = mockk<CurrentUserProvider>()
        val usage = mockk<ClientUsageRedisRepository>()
        val service = QueryCurrentAccountApiKeyUsageServiceImpl(keys, user, usage, clock)

        beforeEach {
            every { user.getCurrentAccount() } returns account
            every { keys.findByAccount(account) } returns Optional.of(key)
        }

        describe("QueryCurrentAccountApiKeyUsageService 클래스의") {
            describe("execute 메서드는") {
                it("분 경계 직후에는 저장 유예 시간이 지난 분까지만 조회한다") {
                    // Given
                    val queryTime = Clock.fixed(to.plusSeconds(5), ZoneOffset.UTC)
                    val query = QueryCurrentAccountApiKeyUsageServiceImpl(keys, user, usage, queryTime)
                    val end = to.minusSeconds(60)
                    val from = end.minus(Duration.ofHours(24))
                    every { usage.read("42", from, Duration.ofHours(1), 24, UsageScope.API_KEY) } returns
                        List(24) { ClientUsageBucket(0, 0, null, true) }

                    // When
                    val result = query.execute("24h")

                    // Then
                    result.series.last().to shouldBe end
                }

                listOf(Triple("24h", 1L, 24), Triple("7d", 24L, 7), Triple("30d", 24L, 30)).forEach { (period, hours, count) ->
                    it("${period}의 완료된 분만 조회하고 키 교체 후에도 같은 이력을 반환한다") {
                        // Given
                        val interval = Duration.ofHours(hours)
                        val from = to.minus(interval.multipliedBy(count.toLong()))
                        every { usage.read("42", from, interval, count, UsageScope.API_KEY) } returns
                            listOf(ClientUsageBucket(200, 1, 7200, true), ClientUsageBucket(50, 0, 1000, false)) +
                            List(count - 2) { ClientUsageBucket(0, 0, null, true) }

                        // When
                        val result = service.execute(period)
                        key.value = UUID.randomUUID()
                        val rotated = service.execute(period)

                        // Then
                        rotated shouldBe result
                        result.apiKeyId shouldBe 42L
                        result.series.size shouldBe count
                        result.series.first().from shouldBe from
                        result.series.first().to shouldBe from.plus(interval)
                        result.series.last().to shouldBe to
                        result.totalRequests shouldBe 250L
                        result.errorRequests shouldBe 1L
                        result.errorRatePercent shouldBe 0.4
                        result.peakUsagePercent shouldBe 72.0
                        result.hasFullCoverage shouldBe false
                    }
                }

                it("요청이 없으면 오류율은 0이고 최고 사용률은 null이다") {
                    // Given
                    every { usage.read("42", any(), Duration.ofHours(1), 24, UsageScope.API_KEY) } returns
                        List(24) { ClientUsageBucket(0, 0, null, true) }

                    // When
                    val result = service.execute("24h")

                    // Then
                    result.errorRatePercent shouldBe 0.0
                    result.peakUsagePercent shouldBe null
                }

                it("지원하지 않는 기간은 400으로 거절한다") {
                    // Given
                    val period = "1d"

                    // When
                    val exception = shouldThrow<ExpectedException> { service.execute(period) }

                    // Then
                    exception.statusCode shouldBe HttpStatus.BAD_REQUEST
                }

                it("본인 키가 없으면 404로 거절한다") {
                    // Given
                    every { keys.findByAccount(account) } returns Optional.empty()

                    // When
                    val exception = shouldThrow<ExpectedException> { service.execute("24h") }

                    // Then
                    exception.statusCode shouldBe HttpStatus.NOT_FOUND
                    verify { keys.findByAccount(account) }
                }
            }
        }
    })
