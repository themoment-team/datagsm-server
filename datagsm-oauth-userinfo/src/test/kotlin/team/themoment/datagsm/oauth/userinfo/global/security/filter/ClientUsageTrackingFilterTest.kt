package team.themoment.datagsm.oauth.userinfo.global.security.filter

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import jakarta.servlet.DispatcherType
import jakarta.servlet.FilterChain
import jakarta.servlet.ServletException
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.security.core.context.SecurityContextHolder
import team.themoment.datagsm.common.global.data.OAuthClientRateLimitEnvironment
import team.themoment.datagsm.common.global.dto.internal.RateLimitConsumeResult
import team.themoment.datagsm.oauth.userinfo.domain.userinfo.service.ClientUsageRecorder
import team.themoment.datagsm.oauth.userinfo.global.security.authentication.OauthAuthenticationToken
import team.themoment.datagsm.oauth.userinfo.global.security.authentication.principal.OauthUserPrincipal
import team.themoment.datagsm.oauth.userinfo.global.security.service.OAuthClientRateLimitService
import tools.jackson.databind.ObjectMapper

class ClientUsageTrackingFilterTest :
    DescribeSpec({
        lateinit var recorder: ClientUsageRecorder
        lateinit var filter: ClientUsageTrackingFilter

        beforeEach {
            recorder = mockk(relaxed = true)
            filter = ClientUsageTrackingFilter(recorder)
            SecurityContextHolder.getContext().authentication =
                OauthAuthenticationToken(OauthUserPrincipal("example@gsm.hs.kr", "client-a"), emptySet())
        }

        afterEach {
            SecurityContextHolder.clearContext()
        }

        describe("ClientUsageTrackingFilter 클래스의") {
            describe("doFilter 메서드는") {
                context("요청 제한 필터의 판정을 감쌀 때") {
                    it("조기 반환한 429와 판정 결과를 한 번 기록한다") {
                        // Given
                        val rateLimitService = mockk<OAuthClientRateLimitService>()
                        every { rateLimitService.tryConsumeAndReturnRemaining("client-a") } returns
                            RateLimitConsumeResult(false, 0, 30)
                        val limitFilter =
                            OAuthClientRateLimitFilter(
                                rateLimitService,
                                OAuthClientRateLimitEnvironment(true, 300, 300, 60),
                                ObjectMapper(),
                            )
                        val request = MockHttpServletRequest("GET", "/userinfo")
                        val response = MockHttpServletResponse()
                        val downstream = mockk<FilterChain>(relaxed = true)

                        // When
                        filter.doFilter(request, response) { req, res -> limitFilter.doFilter(req, res, downstream) }

                        // Then
                        response.status shouldBe 429
                        verify(exactly = 1) { recorder.record("client-a", 429, 10000) }
                        verify(exactly = 0) { downstream.doFilter(any(), any()) }
                    }
                }

                context("처리되지 않은 예외가 발생했을 때") {
                    it("500을 기록하고 오류 디스패치를 중복 집계하지 않는다") {
                        // Given
                        val request = MockHttpServletRequest("GET", "/userinfo")
                        val response = MockHttpServletResponse()

                        // When
                        shouldThrow<ServletException> {
                            filter.doFilter(request, response) { _, _ -> throw ServletException("test") }
                        }
                        request.dispatcherType = DispatcherType.ERROR
                        filter.doFilter(request, response) { _, _ -> }

                        // Then
                        verify(exactly = 1) { recorder.record("client-a", 500, null) }
                        verify(exactly = 1) { recorder.record(any(), any(), any()) }
                    }
                }

                context("클라이언트 인증 정보가 없을 때") {
                    it("UserInfo 응답을 클라이언트별로 집계하지 않는다") {
                        // Given
                        SecurityContextHolder.clearContext()
                        val response = MockHttpServletResponse()

                        // When
                        filter.doFilter(MockHttpServletRequest("GET", "/userinfo"), response) { _, _ -> response.status = 401 }

                        // Then
                        response.status shouldBe 401
                        verify(exactly = 0) { recorder.record(any(), any(), any()) }
                    }
                }
            }
        }
    })
