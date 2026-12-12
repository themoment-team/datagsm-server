package team.themoment.datagsm.oauth.authorization.domain.oauth.service

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.springframework.http.HttpStatus
import org.springframework.security.crypto.password.PasswordEncoder
import team.themoment.datagsm.common.domain.client.entity.ClientJpaEntity
import team.themoment.datagsm.common.domain.client.repository.ClientJpaRepository
import team.themoment.datagsm.common.domain.oauth.dto.request.Oauth2RevokeReqDto
import team.themoment.datagsm.common.domain.oauth.entity.OauthRefreshTokenRedisEntity
import team.themoment.datagsm.common.domain.oauth.exception.OAuthException
import team.themoment.datagsm.common.domain.oauth.repository.OauthRefreshTokenRedisRepository
import team.themoment.datagsm.common.global.dto.internal.RateLimitConsumeResult
import team.themoment.datagsm.oauth.authorization.domain.oauth.service.impl.RevokeOauthTokenServiceImpl
import team.themoment.datagsm.oauth.authorization.global.security.jwt.JwtProvider
import team.themoment.datagsm.oauth.authorization.global.security.service.OAuthClientRateLimitService
import team.themoment.sdk.exception.ExpectedException
import java.util.Optional

class RevokeOauthTokenServiceTest :
    DescribeSpec({

        val mockClientJpaRepository = mockk<ClientJpaRepository>()
        val mockPasswordEncoder = mockk<PasswordEncoder>()
        val mockJwtProvider = mockk<JwtProvider>()
        val mockOauthRefreshTokenRedisRepository = mockk<OauthRefreshTokenRedisRepository>(relaxed = true)
        val mockOauthClientRateLimitService = mockk<OAuthClientRateLimitService>()

        val revokeOauthTokenService =
            RevokeOauthTokenServiceImpl(
                mockClientJpaRepository,
                mockPasswordEncoder,
                mockJwtProvider,
                mockOauthRefreshTokenRedisRepository,
                mockOauthClientRateLimitService,
            )

        afterEach {
            clearAllMocks()
        }

        describe("RevokeOauthTokenService 클래스의") {
            describe("execute 메서드는") {

                val email = "test@gsm.hs.kr"
                val clientId = "client-a"
                val familyId = "family-1"
                val refreshToken = "refresh-token"
                val client =
                    ClientJpaEntity().apply {
                        id = clientId
                        secret = "hashed-secret"
                    }
                val reqDto = Oauth2RevokeReqDto(token = refreshToken, clientId = clientId)

                beforeEach {
                    every { mockOauthClientRateLimitService.tryConsumeAndReturnRemaining(any()) } returns
                        RateLimitConsumeResult(consumed = true, remainingTokens = 299, secondsToWaitForRefill = 0)
                    every { mockClientJpaRepository.findById(clientId) } returns Optional.of(client)
                    every { mockPasswordEncoder.matches("secret", "hashed-secret") } returns true
                    every { mockJwtProvider.validateToken(refreshToken) } returns true
                    every { mockJwtProvider.getEmailFromToken(refreshToken) } returns email
                    every { mockJwtProvider.getClientIdFromToken(refreshToken) } returns clientId
                    every { mockJwtProvider.getFamilyIdFromToken(refreshToken) } returns familyId
                }

                context("유효한 refresh token이 주어졌을 때") {
                    it("그 토큰이 속한 로그인 하나만 폐기해야 한다") {
                        // When
                        revokeOauthTokenService.execute(reqDto)

                        // Then
                        verify(exactly = 1) {
                            mockOauthRefreshTokenRedisRepository.deleteById(OauthRefreshTokenRedisEntity.idOf(email, clientId, familyId))
                        }
                        verify(exactly = 0) {
                            mockOauthRefreshTokenRedisRepository.deleteAll(any<Iterable<OauthRefreshTokenRedisEntity>>())
                        }
                    }

                    it("client_secret이 맞으면 폐기해야 한다") {
                        revokeOauthTokenService.execute(reqDto.copy(clientSecret = "secret"))

                        verify(exactly = 1) { mockOauthRefreshTokenRedisRepository.deleteById(any()) }
                    }
                }

                context("client_secret이 틀렸을 때") {
                    it("invalid_client로 거절하고 폐기하지 않아야 한다") {
                        every { mockPasswordEncoder.matches("wrong", "hashed-secret") } returns false

                        shouldThrow<OAuthException.InvalidClient> {
                            revokeOauthTokenService.execute(reqDto.copy(clientSecret = "wrong"))
                        }
                        verify(exactly = 0) { mockOauthRefreshTokenRedisRepository.deleteById(any()) }
                    }
                }

                context("존재하지 않는 클라이언트일 때") {
                    it("invalid_client로 거절해야 한다") {
                        every { mockClientJpaRepository.findById("unknown") } returns Optional.empty()

                        shouldThrow<OAuthException.InvalidClient> {
                            revokeOauthTokenService.execute(reqDto.copy(clientId = "unknown"))
                        }
                    }
                }

                context("다른 클라이언트에 발급된 토큰일 때") {
                    it("invalid_client로 거절하고 폐기하지 않아야 한다") {
                        every { mockJwtProvider.getClientIdFromToken(refreshToken) } returns "client-b"

                        shouldThrow<OAuthException.InvalidClient> {
                            revokeOauthTokenService.execute(reqDto)
                        }
                        verify(exactly = 0) { mockOauthRefreshTokenRedisRepository.deleteById(any()) }
                    }
                }

                // RFC 7009 2.2: 유효하지 않은 토큰도 폐기된 것과 같으므로 성공으로 응답한다.
                context("서명이 틀리거나 만료된 토큰일 때") {
                    it("예외 없이 끝나고 아무것도 폐기하지 않아야 한다") {
                        every { mockJwtProvider.validateToken("invalid-token") } returns false

                        revokeOauthTokenService.execute(reqDto.copy(token = "invalid-token"))

                        verify(exactly = 0) { mockOauthRefreshTokenRedisRepository.deleteById(any()) }
                    }
                }

                context("access token일 때") {
                    it("서버에서 폐기할 수 없으므로 unsupported_token_type으로 거절해야 한다") {
                        every { mockJwtProvider.validateToken("access-token") } returns true
                        every { mockJwtProvider.getFamilyIdFromToken("access-token") } returns null
                        every { mockJwtProvider.isAccessToken("access-token") } returns true

                        val exception =
                            shouldThrow<OAuthException.UnsupportedTokenType> {
                                revokeOauthTokenService.execute(reqDto.copy(token = "access-token"))
                            }
                        exception.error shouldBe "unsupported_token_type"
                        verify(exactly = 0) { mockOauthRefreshTokenRedisRepository.deleteById(any()) }
                    }
                }

                // 배포 직후 BFF가 로그아웃하며 보내는 토큰이 여기에 해당한다. 400을 주면 로그아웃이 실패로 처리될 수 있다.
                context("familyId 도입 전에 발급된 refresh token일 때") {
                    it("이미 쓸 수 없는 토큰이므로 예외 없이 끝나고 아무것도 폐기하지 않아야 한다") {
                        every { mockJwtProvider.validateToken("legacy-refresh-token") } returns true
                        every { mockJwtProvider.getFamilyIdFromToken("legacy-refresh-token") } returns null
                        every { mockJwtProvider.isAccessToken("legacy-refresh-token") } returns false

                        revokeOauthTokenService.execute(reqDto.copy(token = "legacy-refresh-token"))

                        verify(exactly = 0) { mockOauthRefreshTokenRedisRepository.deleteById(any()) }
                    }
                }

                context("token이 비어 있을 때") {
                    it("invalid_request로 거절해야 한다") {
                        shouldThrow<OAuthException.InvalidRequest> {
                            revokeOauthTokenService.execute(reqDto.copy(token = " "))
                        }
                        verify(exactly = 0) { mockJwtProvider.validateToken(any()) }
                    }
                }

                context("client_id가 없을 때") {
                    it("invalid_request로 거절해야 한다") {
                        shouldThrow<OAuthException.InvalidRequest> {
                            revokeOauthTokenService.execute(reqDto.copy(clientId = null))
                        }
                    }
                }

                context("클라이언트 요청 한도를 넘었을 때") {
                    it("429로 거절하고 폐기하지 않아야 한다") {
                        every { mockOauthClientRateLimitService.tryConsumeAndReturnRemaining(clientId) } returns
                            RateLimitConsumeResult(consumed = false, remainingTokens = 0, secondsToWaitForRefill = 10)

                        val exception =
                            shouldThrow<ExpectedException> {
                                revokeOauthTokenService.execute(reqDto)
                            }
                        exception.statusCode shouldBe HttpStatus.TOO_MANY_REQUESTS
                        verify(exactly = 0) { mockOauthRefreshTokenRedisRepository.deleteById(any()) }
                    }
                }
            }
        }
    })
