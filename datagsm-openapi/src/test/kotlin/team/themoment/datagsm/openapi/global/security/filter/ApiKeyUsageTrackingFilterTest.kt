package team.themoment.datagsm.openapi.global.security.filter

import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import jakarta.servlet.FilterChain
import org.springframework.dao.DataAccessResourceFailureException
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.security.core.context.SecurityContextHolder
import team.themoment.datagsm.common.domain.auth.entity.ApiKey
import team.themoment.datagsm.common.domain.client.repository.ClientUsageDelta
import team.themoment.datagsm.common.domain.client.repository.ClientUsageRedisRepository
import team.themoment.datagsm.common.domain.client.repository.UsageScope
import team.themoment.datagsm.common.global.dto.internal.RateLimitConsumeResult
import team.themoment.datagsm.openapi.global.security.authentication.ApiKeyAuthenticationToken
import team.themoment.datagsm.openapi.global.security.authentication.principal.ApiKeyPrincipal
import team.themoment.datagsm.openapi.global.security.service.ApiKeyUsageRecorder
import team.themoment.datagsm.openapi.global.security.service.RateLimitService
import tools.jackson.databind.ObjectMapper
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class ApiKeyUsageTrackingFilterTest :
    DescribeSpec({
        val hour = Instant.parse("2026-12-14T01:00:00Z")
        lateinit var key: ApiKey
        lateinit var repository: ClientUsageRedisRepository
        lateinit var limiter: RateLimitService
        lateinit var recorder: ApiKeyUsageRecorder
        lateinit var tracking: ApiKeyUsageTrackingFilter

        beforeEach {
            key = ApiKey().apply { id = 42L }
            repository = mockk(relaxed = true)
            limiter = mockk()
            recorder = ApiKeyUsageRecorder(repository, Clock.fixed(hour.plusSeconds(60), ZoneOffset.UTC))
            recorder.start()
            tracking = ApiKeyUsageTrackingFilter(recorder)
            SecurityContextHolder.getContext().authentication =
                ApiKeyAuthenticationToken(ApiKeyPrincipal("user@gsm.hs.kr", key), emptySet())
        }

        afterEach { SecurityContextHolder.clearContext() }

        fun request(flush: Boolean = true): Int {
            val response = MockHttpServletResponse()
            val filter = RateLimitFilter(limiter, ObjectMapper())
            tracking.doFilter(MockHttpServletRequest("GET", "/v1/clubs"), response) { req, res ->
                filter.doFilter(req, res, FilterChain { _, _ -> response.status = 403 })
            }
            if (flush) recorder.flush()
            return response.status
        }

        describe("ApiKeyUsageTrackingFilter 클래스의") {
            describe("doFilter 메서드는") {
                it("429가 발생하면 요청과 오류를 집계하고 소진율을 100%로 기록한다") {
                    // Given
                    every { limiter.tryConsumeAndReturnRemaining(key) } returns RateLimitConsumeResult(false, 0, 30)

                    // When
                    val status = request()

                    // Then
                    status shouldBe 429
                    val delta = mapOf(1 to ClientUsageDelta(1, 1, 10000))
                    verify(exactly = 1) { repository.recordBatch("42", hour, any(), 1, delta, UsageScope.API_KEY) }
                }

                it("충전된 토큰을 다시 사용해 분당 요청 수가 용량을 넘어도 소진율은 100%를 넘지 않는다") {
                    // Given
                    every { limiter.tryConsumeAndReturnRemaining(key) } returnsMany
                        List(197) { index -> RateLimitConsumeResult(true, maxOf(0L, 99L - index), 0) }

                    // When
                    repeat(197) { request(flush = false) }
                    recorder.flush()

                    // Then
                    verify(exactly = 1) {
                        repository.recordBatch("42", hour, any(), 1, mapOf(1 to ClientUsageDelta(197, 197, 10000)), UsageScope.API_KEY)
                    }
                }

                it("분 경계에서 이전 분의 차감까지 반영된 잔여 토큰으로 소진율을 계산한다") {
                    // Given
                    every { limiter.tryConsumeAndReturnRemaining(key) } returns RateLimitConsumeResult(true, 28, 0)

                    // When
                    val status = request()

                    // Then
                    status shouldBe 403
                    val delta = mapOf(1 to ClientUsageDelta(1, 1, 7200))
                    verify(exactly = 1) { repository.recordBatch("42", hour, any(), 1, delta, UsageScope.API_KEY) }
                }

                it("제한이 비활성화된 요청은 사용률 측정 없이 집계한다") {
                    // Given
                    every { limiter.tryConsumeAndReturnRemaining(key) } returns
                        RateLimitConsumeResult(true, 100, 0, rateLimitEnabled = false)

                    // When
                    request()

                    // Then
                    val delta = mapOf(1 to ClientUsageDelta(1, 1, null))
                    verify(exactly = 1) { repository.recordBatch("42", hour, any(), 1, delta, UsageScope.API_KEY) }
                }

                it("제한 면제 키는 토큰을 차감하지 않고 요청만 집계한다") {
                    // Given
                    key.scopes = setOf("*:*")

                    // When
                    request()

                    // Then
                    verify(exactly = 0) { limiter.tryConsumeAndReturnRemaining(any()) }
                    val delta = mapOf(1 to ClientUsageDelta(1, 1, null))
                    verify(exactly = 1) { repository.recordBatch("42", hour, any(), 1, delta, UsageScope.API_KEY) }
                }

                it("저장 실패 후 같은 묶음을 재시도하고 실패한 분을 API 키 영역에 표시한다") {
                    // Given
                    val delta = mapOf(1 to ClientUsageDelta(1, 1, 10000))
                    val writers = mutableListOf<String>()
                    every { limiter.tryConsumeAndReturnRemaining(key) } returns RateLimitConsumeResult(true, 0, 0)
                    every { repository.recordBatch("42", hour, capture(writers), 1, delta, UsageScope.API_KEY) } throws
                        DataAccessResourceFailureException("Redis unavailable") andThen Unit

                    // When
                    request()
                    recorder.flush()

                    // Then
                    writers.size shouldBe 2
                    writers.first() shouldBe writers.last()
                    verify(exactly = 1) {
                        repository.recordBatchFailure("42", hour, writers.first(), 1, setOf(1), UsageScope.API_KEY)
                    }
                }

                it("API 키 인증이 없으면 집계하지 않는다") {
                    // Given
                    SecurityContextHolder.clearContext()

                    // When
                    request()

                    // Then
                    verify(exactly = 0) { repository.recordBatch(any(), any(), any(), any(), any(), any()) }
                }
            }
        }
    })
