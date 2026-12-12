package team.themoment.datagsm.oauth.authorization.domain.oauth.service

import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import team.themoment.datagsm.common.domain.oauth.dto.request.OauthLogoutReqDto
import team.themoment.datagsm.common.domain.oauth.entity.IdpSessionRedisEntity
import team.themoment.datagsm.common.domain.oauth.entity.OauthRefreshTokenRedisEntity
import team.themoment.datagsm.common.domain.oauth.repository.IdpSessionRedisRepository
import team.themoment.datagsm.common.domain.oauth.repository.OauthRefreshTokenRedisRepository
import team.themoment.datagsm.common.global.data.OauthEnvironment
import team.themoment.datagsm.oauth.authorization.domain.oauth.service.impl.LogoutIdpSessionServiceImpl
import team.themoment.datagsm.oauth.authorization.global.security.jwt.JwtProvider

class LogoutIdpSessionServiceTest :
    DescribeSpec({

        val mockIdpSessionRedisRepository = mockk<IdpSessionRedisRepository>(relaxed = true)
        val mockOauthRefreshTokenRedisRepository = mockk<OauthRefreshTokenRedisRepository>(relaxed = true)
        val mockJwtProvider = mockk<JwtProvider>()
        val mockOauthEnvironment = mockk<OauthEnvironment>()

        val logoutIdpSessionService =
            LogoutIdpSessionServiceImpl(
                mockIdpSessionRedisRepository,
                mockOauthRefreshTokenRedisRepository,
                mockJwtProvider,
                mockOauthEnvironment,
            )

        afterEach {
            clearAllMocks()
        }

        describe("LogoutIdpSessionService 클래스의") {
            describe("execute 메서드는") {

                val testSessionId = "session-1"
                val email = "test@gsm.hs.kr"
                val clientId = "client-a"
                val familyId = "family-1"
                val refreshToken = "refresh-token"

                beforeEach {
                    every { mockOauthEnvironment.idpSessionCookieName } returns "datagsm_idp_session"
                    every { mockOauthEnvironment.idpSessionCookieSecure } returns true
                    every { mockOauthEnvironment.idpSessionExpirationSeconds } returns 28800L
                    every { mockJwtProvider.validateToken(refreshToken) } returns true
                    every { mockJwtProvider.getEmailFromToken(refreshToken) } returns email
                    every { mockJwtProvider.getClientIdFromToken(refreshToken) } returns clientId
                    every { mockJwtProvider.getFamilyIdFromToken(refreshToken) } returns familyId
                }

                context("유효한 세션 쿠키가 주어졌을 때") {
                    it("현재 브라우저의 IdP 세션만 삭제하고 204를 반환해야 한다") {
                        val response = logoutIdpSessionService.execute(testSessionId, null)

                        response.statusCode shouldBe HttpStatus.NO_CONTENT
                        verify(exactly = 1) { mockIdpSessionRedisRepository.deleteById(testSessionId) }
                        verify(exactly = 0) { mockIdpSessionRedisRepository.deleteAll(any<Iterable<IdpSessionRedisEntity>>()) }
                    }

                    it("refresh token은 삭제하지 않아야 한다") {
                        logoutIdpSessionService.execute(testSessionId, null)

                        verify(exactly = 0) { mockOauthRefreshTokenRedisRepository.deleteById(any()) }
                        verify(exactly = 0) {
                            mockOauthRefreshTokenRedisRepository.deleteAll(any<Iterable<OauthRefreshTokenRedisEntity>>())
                        }
                    }

                    it("쿠키를 즉시 만료시켜야 한다") {
                        val response = logoutIdpSessionService.execute(testSessionId, null)

                        val setCookie = response.headers.getFirst(HttpHeaders.SET_COOKIE) ?: ""
                        setCookie shouldContain "datagsm_idp_session="
                        setCookie shouldContain "Max-Age=0"
                    }

                    // 브라우저는 name/path/domain이 모두 일치해야 기존 쿠키를 덮어쓴다.
                    // 발급 시 속성과 어긋나면 로그아웃이 조용히 실패한다.
                    it("발급 시와 같은 속성으로 쿠키를 덮어써야 한다") {
                        val response = logoutIdpSessionService.execute(testSessionId, null)

                        val setCookie = response.headers.getFirst(HttpHeaders.SET_COOKIE) ?: ""
                        // "Path=/" 부분 일치로 검사하면 Path=/v1 같은 불일치도 통과하므로
                        // 속성 단위로 잘라 정확히 비교한다.
                        val attributes = setCookie.split("; ").map { it.trim() }
                        attributes.contains("Path=/") shouldBe true
                        setCookie shouldContain "HttpOnly"
                        setCookie shouldContain "Secure"
                        setCookie shouldContain "SameSite=Lax"
                    }
                }

                context("유효한 refresh token이 주어졌을 때") {
                    it("그 토큰이 속한 로그인 하나만 폐기해야 한다") {
                        val response = logoutIdpSessionService.execute(testSessionId, OauthLogoutReqDto(refreshToken))

                        response.statusCode shouldBe HttpStatus.NO_CONTENT
                        verify(exactly = 1) {
                            mockOauthRefreshTokenRedisRepository.deleteById(OauthRefreshTokenRedisEntity.idOf(email, clientId, familyId))
                        }
                        verify(exactly = 0) {
                            mockOauthRefreshTokenRedisRepository.deleteAll(any<Iterable<OauthRefreshTokenRedisEntity>>())
                        }
                        verify(exactly = 1) { mockIdpSessionRedisRepository.deleteById(testSessionId) }
                    }

                    // IdP 세션(8시간)이 끝난 뒤에도 앱은 refresh token으로 자기 로그인을 끊을 수 있어야 한다.
                    it("세션 쿠키가 없어도 그 로그인을 폐기해야 한다") {
                        logoutIdpSessionService.execute(null, OauthLogoutReqDto(refreshToken))

                        verify(exactly = 1) {
                            mockOauthRefreshTokenRedisRepository.deleteById(OauthRefreshTokenRedisEntity.idOf(email, clientId, familyId))
                        }
                        verify(exactly = 0) { mockIdpSessionRedisRepository.deleteById(any()) }
                    }
                }

                context("서명이 틀리거나 만료된 refresh token이 주어졌을 때") {
                    it("아무 토큰도 삭제하지 않고 동일하게 204를 반환해야 한다") {
                        every { mockJwtProvider.validateToken("invalid-token") } returns false

                        val response = logoutIdpSessionService.execute(null, OauthLogoutReqDto("invalid-token"))

                        response.statusCode shouldBe HttpStatus.NO_CONTENT
                        verify(exactly = 0) { mockOauthRefreshTokenRedisRepository.deleteById(any()) }
                    }
                }

                context("familyId가 없는 토큰이 주어졌을 때") {
                    it("아무 토큰도 삭제하지 않아야 한다") {
                        every { mockJwtProvider.validateToken("access-token") } returns true
                        every { mockJwtProvider.getFamilyIdFromToken("access-token") } returns null

                        val response = logoutIdpSessionService.execute(null, OauthLogoutReqDto("access-token"))

                        response.statusCode shouldBe HttpStatus.NO_CONTENT
                        verify(exactly = 0) { mockOauthRefreshTokenRedisRepository.deleteById(any()) }
                    }
                }

                context("빈 문자열 refresh token이 주어졌을 때") {
                    it("토큰 검증과 삭제를 시도하지 않아야 한다") {
                        logoutIdpSessionService.execute(null, OauthLogoutReqDto(""))

                        verify(exactly = 0) { mockJwtProvider.validateToken(any()) }
                        verify(exactly = 0) { mockOauthRefreshTokenRedisRepository.deleteById(any()) }
                    }
                }

                context("세션 쿠키와 본문이 모두 없을 때") {
                    it("세션 존재 여부를 노출하지 않도록 동일하게 204를 반환해야 한다") {
                        val response = logoutIdpSessionService.execute(null, null)

                        response.statusCode shouldBe HttpStatus.NO_CONTENT
                        verify(exactly = 0) { mockIdpSessionRedisRepository.deleteById(any()) }
                        verify(exactly = 0) { mockOauthRefreshTokenRedisRepository.deleteById(any()) }
                    }

                    it("잔여 쿠키가 남지 않도록 만료 쿠키는 내려줘야 한다") {
                        val response = logoutIdpSessionService.execute(null, null)

                        (response.headers.getFirst(HttpHeaders.SET_COOKIE) ?: "") shouldContain "Max-Age=0"
                    }
                }

                context("빈 문자열 쿠키가 주어졌을 때") {
                    it("삭제를 시도하지 않아야 한다") {
                        logoutIdpSessionService.execute("", null)

                        verify(exactly = 0) { mockIdpSessionRedisRepository.deleteById(any()) }
                    }
                }

                context("HTTP 로컬 환경일 때") {
                    it("Secure 속성 없이 쿠키를 만료시켜야 한다") {
                        every { mockOauthEnvironment.idpSessionCookieSecure } returns false

                        val response = logoutIdpSessionService.execute(testSessionId, null)

                        (response.headers.getFirst(HttpHeaders.SET_COOKIE) ?: "").contains("Secure") shouldBe false
                    }
                }
            }
        }
    })
