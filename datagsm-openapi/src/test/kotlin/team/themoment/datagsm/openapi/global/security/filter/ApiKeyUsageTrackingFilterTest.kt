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

        fun request(decision: Instant): Int {
            val response = MockHttpServletResponse()
            val filter = RateLimitFilter(limiter, ObjectMapper(), Clock.fixed(decision, ZoneOffset.UTC))
            tracking.doFilter(MockHttpServletRequest("GET", "/v1/clubs"), response) { req, res ->
                filter.doFilter(req, res, FilterChain { _, _ -> response.status = 403 })
            }
            recorder.flush()
            return response.status
        }

        describe("ApiKeyUsageTrackingFilter 클래스의") {
            describe("doFilter 메서드는") {
                it("429를 요청과 오류에만 포함한다") {
                    // Given
                    every { limiter.tryConsumeAndReturnRemaining(key) } returns RateLimitConsumeResult(false, 0, 30, 600.0)

                    // When
                    val status = request(hour.plusSeconds(60))

                    // Then
                    status shouldBe 429
                    val delta = mapOf(1 to ClientUsageDelta(1, 1, null, 0, 600.0))
                    verify(exactly = 1) { repository.recordBatch("42", hour, any(), 1, delta, UsageScope.API_KEY) }
                }

                it("분 경계를 넘긴 403 요청은 차감과 응답을 각각 해당 분에 기록한다") {
                    // Given
                    every { limiter.tryConsumeAndReturnRemaining(key) } returns RateLimitConsumeResult(true, 599, 0, 600.0)

                    // When
                    val status = request(hour.plusSeconds(59))

                    // Then
                    status shouldBe 403
                    val delta = mapOf(0 to ClientUsageDelta(0, 0, null, 1, 600.0), 1 to ClientUsageDelta(1, 1, null))
                    verify(exactly = 1) { repository.recordBatch("42", hour, any(), 1, delta, UsageScope.API_KEY) }
                }

                it("제한이 비활성화된 요청은 사용률 측정 없이 집계한다") {
                    // Given
                    every { limiter.tryConsumeAndReturnRemaining(key) } returns RateLimitConsumeResult(true, 600, 0)

                    // When
                    request(hour.plusSeconds(60))

                    // Then
                    val delta = mapOf(1 to ClientUsageDelta(1, 1, null))
                    verify(exactly = 1) { repository.recordBatch("42", hour, any(), 1, delta, UsageScope.API_KEY) }
                }

                it("제한 면제 키는 토큰을 차감하지 않고 요청만 집계한다") {
                    // Given
                    key.scopes = setOf("*:*")

                    // When
                    request(hour)

                    // Then
                    verify(exactly = 0) { limiter.tryConsumeAndReturnRemaining(any()) }
                    val delta = mapOf(1 to ClientUsageDelta(1, 1, null))
                    verify(exactly = 1) { repository.recordBatch("42", hour, any(), 1, delta, UsageScope.API_KEY) }
                }

                it("저장 실패 후 같은 묶음을 재시도하고 실패한 분을 API 키 영역에 표시한다") {
                    // Given
                    val delta = mapOf(1 to ClientUsageDelta(1, 1, null, 1, 600.0))
                    val writers = mutableListOf<String>()
                    every { limiter.tryConsumeAndReturnRemaining(key) } returns RateLimitConsumeResult(true, 599, 0, 600.0)
                    every { repository.recordBatch("42", hour, capture(writers), 1, delta, UsageScope.API_KEY) } throws
                        DataAccessResourceFailureException("Redis unavailable") andThen Unit

                    // When
                    request(hour.plusSeconds(60))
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
                    request(hour)

                    // Then
                    verify(exactly = 0) { repository.recordBatch(any(), any(), any(), any(), any(), any()) }
                }
            }
        }
    })
