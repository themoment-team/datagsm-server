package team.themoment.datagsm.oauth.authorization.global.security.config

import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import jakarta.servlet.Filter
import org.springframework.context.annotation.AnnotatedBeanDefinitionReader
import org.springframework.http.HttpStatus
import org.springframework.mock.web.MockFilterChain
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.mock.web.MockServletContext
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.web.context.support.GenericWebApplicationContext
import org.springframework.web.cors.CorsConfigurationSource
import org.springframework.web.cors.UrlBasedCorsConfigurationSource
import team.themoment.datagsm.oauth.authorization.global.data.MfaEnvironment
import team.themoment.datagsm.oauth.authorization.global.security.authentication.OauthAuthenticationToken
import team.themoment.datagsm.oauth.authorization.global.security.authentication.principal.OauthUserPrincipal
import team.themoment.datagsm.oauth.authorization.global.security.handler.CustomAuthenticationEntryPoint
import team.themoment.datagsm.oauth.authorization.global.security.jwt.JwtProvider
import tools.jackson.databind.ObjectMapper
import java.util.function.Supplier

class SecurityConfigTest :
    DescribeSpec({
        // 토큰 문자열을 그대로 clientId로 쓴다.
        val jwtProvider =
            mockk<JwtProvider> {
                every { extractToken(any()) } answers { firstArg<String>().removePrefix("Bearer ") }
                every { getAuthentication(any()) } answers
                    { OauthAuthenticationToken(OauthUserPrincipal("user@gsm.hs.kr", firstArg(), "hash"), emptySet()) }
            }

        fun statusOf(
            path: String,
            clientId: String?,
            allowedClientIds: Set<String> = setOf("datagsm-web"),
        ): Int =
            GenericWebApplicationContext(MockServletContext()).use { context ->
                context.registerBean("configure", CorsConfigurationSource::class.java, Supplier { UrlBasedCorsConfigurationSource() })
                context.registerBean(JwtProvider::class.java, Supplier { jwtProvider })
                context.registerBean(ObjectMapper::class.java, Supplier { ObjectMapper() })
                context.registerBean(
                    CustomAuthenticationEntryPoint::class.java,
                    Supplier { CustomAuthenticationEntryPoint(ObjectMapper()) },
                )
                context.registerBean(
                    MfaEnvironment::class.java,
                    Supplier { MfaEnvironment(false, "datagsm.kr", emptySet(), allowedClientIds) },
                )
                AnnotatedBeanDefinitionReader(context).register(SecurityConfig::class.java)
                context.refresh()

                val request =
                    MockHttpServletRequest("GET", path).apply {
                        clientId?.let { addHeader("Authorization", "Bearer $it") }
                    }
                val response = MockHttpServletResponse()
                context
                    .getBean("springSecurityFilterChain", Filter::class.java)
                    .doFilter(request, response, MockFilterChain())
                response.status
            }

        afterEach { SecurityContextHolder.clearContext() }

        describe("SecurityConfig 클래스의") {
            describe("securityFilterChain 메서드는") {
                context("추가 인증 경로를 호출할 때") {
                    it("허용한 클라이언트의 토큰만 통과시켜야 한다") {
                        statusOf("/v1/mfa", "datagsm-web") shouldBe HttpStatus.OK.value()
                        statusOf("/v1/mfa/passkeys/1", "third-party") shouldBe HttpStatus.FORBIDDEN.value()
                        statusOf("/v1/mfa", null) shouldBe HttpStatus.UNAUTHORIZED.value()
                    }

                    it("허용한 클라이언트가 설정되지 않았으면 모두 거부해야 한다") {
                        statusOf("/v1/mfa", "datagsm-web", emptySet()) shouldBe HttpStatus.FORBIDDEN.value()
                    }
                }

                context("로그인 도중의 추가 인증 경로를 호출할 때") {
                    it("아직 access token이 없으므로 토큰 없이 통과시켜야 한다") {
                        statusOf("/v1/oauth/mfa/challenges", null) shouldBe HttpStatus.OK.value()
                    }
                }

                context("다른 경로를 호출할 때") {
                    it("지금처럼 모두 통과시켜야 한다") {
                        statusOf("/v1/oauth/session", null) shouldBe HttpStatus.OK.value()
                        statusOf("/v1/oauth/session", "third-party") shouldBe HttpStatus.OK.value()
                    }
                }
            }
        }
    })
