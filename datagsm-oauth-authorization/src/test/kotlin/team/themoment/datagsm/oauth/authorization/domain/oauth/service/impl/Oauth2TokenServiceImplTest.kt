package team.themoment.datagsm.oauth.authorization.domain.oauth.service.impl

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.springframework.security.crypto.password.PasswordEncoder
import team.themoment.datagsm.common.domain.account.entity.AccountJpaEntity
import team.themoment.datagsm.common.domain.account.entity.constant.AccountObjectType
import team.themoment.datagsm.common.domain.account.entity.constant.AccountRole
import team.themoment.datagsm.common.domain.account.repository.AccountJpaRepository
import team.themoment.datagsm.common.domain.application.entity.ApplicationJpaEntity
import team.themoment.datagsm.common.domain.application.entity.OAuthScopeJpaEntity
import team.themoment.datagsm.common.domain.application.repository.OAuthScopeJpaRepository
import team.themoment.datagsm.common.domain.client.entity.ClientJpaEntity
import team.themoment.datagsm.common.domain.client.entity.constant.OAuthScope
import team.themoment.datagsm.common.domain.client.repository.ClientJpaRepository
import team.themoment.datagsm.common.domain.oauth.dto.request.Oauth2TokenReqDto
import team.themoment.datagsm.common.domain.oauth.entity.OauthCodeRedisEntity
import team.themoment.datagsm.common.domain.oauth.entity.OauthRefreshTokenRedisEntity
import team.themoment.datagsm.common.domain.oauth.exception.OAuthException
import team.themoment.datagsm.common.domain.oauth.repository.OauthCodeRedisRepository
import team.themoment.datagsm.common.domain.oauth.repository.OauthRefreshTokenRedisRepository
import team.themoment.datagsm.common.domain.student.entity.StudentDataEditRequestJpaEntity
import team.themoment.datagsm.common.domain.student.repository.StudentDataEditRequestJpaRepository
import team.themoment.datagsm.common.global.data.OauthEnvironment
import team.themoment.datagsm.common.global.dto.internal.RateLimitConsumeResult
import team.themoment.datagsm.oauth.authorization.domain.oauth.component.PendingStudentDataEditChecker
import team.themoment.datagsm.oauth.authorization.global.data.OauthJwtProvisionEnvironment
import team.themoment.datagsm.oauth.authorization.global.security.jwt.JwtProvider
import team.themoment.datagsm.oauth.authorization.global.security.service.OAuthClientRateLimitService
import java.time.Duration
import java.util.Optional

class Oauth2TokenServiceImplTest :
    DescribeSpec({

        val mockOauthCodeRedisRepository = mockk<OauthCodeRedisRepository>()
        val mockOauthRefreshTokenRedisRepository = mockk<OauthRefreshTokenRedisRepository>()
        val mockClientJpaRepository = mockk<ClientJpaRepository>()
        val mockAccountJpaRepository = mockk<AccountJpaRepository>()
        val mockPasswordEncoder = mockk<PasswordEncoder>()
        val mockJwtProvider = mockk<JwtProvider>()
        val mockJwtEnvironment = mockk<OauthJwtProvisionEnvironment>()
        val mockOAuthScopeJpaRepository = mockk<OAuthScopeJpaRepository>()
        val mockOauthClientRateLimitService = mockk<OAuthClientRateLimitService>()
        val mockOauthEnvironment = mockk<OauthEnvironment>()
        val mockStudentDataEditRequestJpaRepository = mockk<StudentDataEditRequestJpaRepository>()

        val service =
            Oauth2TokenServiceImpl(
                mockOauthCodeRedisRepository,
                mockOauthRefreshTokenRedisRepository,
                mockClientJpaRepository,
                mockAccountJpaRepository,
                mockPasswordEncoder,
                mockJwtProvider,
                mockJwtEnvironment,
                mockOAuthScopeJpaRepository,
                mockOauthClientRateLimitService,
                mockOauthEnvironment,
                PendingStudentDataEditChecker(mockStudentDataEditRequestJpaRepository),
            )

        val mockApplication =
            ApplicationJpaEntity().apply {
                id = "self"
                name = "Test App"
                account = mockk()
            }
        val mockScopeEntity =
            OAuthScopeJpaEntity().apply {
                scopeName = "read"
                description = "내 정보 조회"
                application = mockApplication
            }

        afterEach {
            clearAllMocks()
        }

        beforeEach {
            every { mockOauthClientRateLimitService.tryConsumeAndReturnRemaining(any()) } returns
                RateLimitConsumeResult(consumed = true, remainingTokens = 299, secondsToWaitForRefill = 0)
            every { mockOauthCodeRedisRepository.claimUsage(any(), any(), any()) } returns true
            every { mockOauthCodeRedisRepository.releaseUsage(any()) } returns Unit
            every { mockOauthEnvironment.codeExpirationSeconds } returns 300L
        }

        describe("Oauth2TokenServiceImpl 클래스의") {
            describe("execute 메서드는") {

                context("grant_type=authorization_code로 토큰을 요청할 때") {
                    val reqDto =
                        Oauth2TokenReqDto(
                            grantType = "authorization_code",
                            code = "test-code",
                            clientId = "test-client",
                            clientSecret = "test-secret",
                            redirectUri = "https://example.com/callback",
                        )

                    val code =
                        OauthCodeRedisEntity(
                            email = "test@gsm.hs.kr",
                            clientId = "test-client",
                            redirectUri = "https://example.com/callback",
                            codeChallenge = null,
                            codeChallengeMethod = null,
                            scopes = setOf("self:read"),
                            code = "test-code",
                            ttl = 300,
                        )

                    val client =
                        ClientJpaEntity().apply {
                            id = "test-client"
                            secret = "hashed-secret"
                            redirectUrls = setOf("https://example.com/callback")
                            scopes.add("self:read")
                        }

                    val account =
                        AccountJpaEntity().apply {
                            email = "test@gsm.hs.kr"
                            role = AccountRole.USER
                        }

                    beforeEach {
                        every { mockOauthCodeRedisRepository.findById("test-code") } returns Optional.of(code)
                        every { mockClientJpaRepository.findById("test-client") } returns Optional.of(client)
                        every { mockPasswordEncoder.matches("test-secret", "hashed-secret") } returns true
                        every { mockAccountJpaRepository.findByEmail("test@gsm.hs.kr") } returns Optional.of(account)
                        every { mockJwtProvider.generateOauthAccessToken(any(), any(), any(), any()) } returns "access-token"
                        every { mockJwtProvider.generateOauthRefreshToken(any(), any(), any()) } returns "refresh-token"
                        every { mockJwtEnvironment.accessTokenExpiration } returns 3600000L
                        every { mockJwtEnvironment.refreshTokenExpiration } returns 2592000000L
                        every { mockOauthRefreshTokenRedisRepository.deleteById(any()) } returns Unit
                        every { mockOauthRefreshTokenRedisRepository.findAllByEmailAndClientId(any(), any()) } returns emptyList()
                        every { mockOauthRefreshTokenRedisRepository.deleteAll(any<Iterable<OauthRefreshTokenRedisEntity>>()) } returns Unit
                        every { mockOauthRefreshTokenRedisRepository.save(any()) } answers { firstArg() }
                        every { mockOauthCodeRedisRepository.delete(any()) } returns Unit
                        every { mockOAuthScopeJpaRepository.findAllByApplicationIdIn(setOf("self")) } returns listOf(mockScopeEntity)
                    }

                    it("표준 응답 형식으로 토큰이 반환된다") {
                        val result = service.execute(reqDto)

                        result.accessToken shouldBe "access-token"
                        result.tokenType shouldBe "Bearer"
                        result.expiresIn shouldBe 3600L
                        result.refreshToken shouldBe "refresh-token"
                        result.scope shouldNotBe null

                        verify(exactly = 1) { mockOauthCodeRedisRepository.findById("test-code") }
                        verify(exactly = 1) { mockOauthCodeRedisRepository.delete(code) }
                    }

                    it("인가 코드 사용권을 코드 유효시간 동안 선점한다") {
                        service.execute(reqDto)

                        verify(exactly = 1) {
                            mockOauthCodeRedisRepository.claimUsage("test-code", "test-client", Duration.ofSeconds(300))
                        }
                    }

                    it("로그인할 때마다 서로 다른 family로 저장하고 다른 로그인의 refresh token은 지우지 않는다") {
                        // Given
                        val saved = mutableListOf<OauthRefreshTokenRedisEntity>()
                        val familyIds = mutableListOf<String>()
                        every { mockJwtProvider.generateOauthRefreshToken(any(), any(), capture(familyIds)) } returns "refresh-token"
                        every { mockOauthRefreshTokenRedisRepository.save(capture(saved)) } answers { firstArg() }

                        // When
                        service.execute(reqDto)
                        service.execute(reqDto)

                        // Then
                        familyIds.toSet().size shouldBe 2
                        saved.map { it.id } shouldBe familyIds.map { "test@gsm.hs.kr:test-client:$it" }
                        verify(exactly = 0) { mockOauthRefreshTokenRedisRepository.deleteById(any()) }
                        verify(exactly = 2) { mockOauthRefreshTokenRedisRepository.deleteAll(emptyList()) }
                    }

                    context("저장된 family 개수가 상한에 도달했을 때") {
                        fun family(index: Int) =
                            OauthRefreshTokenRedisEntity(
                                id = "test@gsm.hs.kr:test-client:family-$index",
                                email = "test@gsm.hs.kr",
                                clientId = "test-client",
                                token = "refresh-token-$index",
                                scopes = setOf("self:read"),
                                ttl = 2592000L,
                                issuedAt = index.toLong(),
                            )

                        it("가장 오래된 family부터 폐기해 새 family를 포함한 10개만 남긴다") {
                            // Given
                            every {
                                mockOauthRefreshTokenRedisRepository.findAllByEmailAndClientId("test@gsm.hs.kr", "test-client")
                            } returns (1..10).map { family(it) }.shuffled()

                            // When
                            service.execute(reqDto)

                            // Then
                            verify(exactly = 1) { mockOauthRefreshTokenRedisRepository.deleteAll(listOf(family(1))) }
                            verify(exactly = 1) { mockOauthRefreshTokenRedisRepository.save(any()) }
                        }

                        it("상한보다 적으면 아무 family도 폐기하지 않는다") {
                            // Given
                            every {
                                mockOauthRefreshTokenRedisRepository.findAllByEmailAndClientId("test@gsm.hs.kr", "test-client")
                            } returns (1..9).map { family(it) }

                            // When
                            service.execute(reqDto)

                            // Then
                            verify(exactly = 1) { mockOauthRefreshTokenRedisRepository.deleteAll(emptyList()) }
                        }
                    }

                    context("인가 코드 발급 후 client에서 일부 scope가 제거되었을 때") {
                        beforeEach {
                            every { mockOauthCodeRedisRepository.findById("test-code") } returns
                                Optional.of(code.copy(scopes = setOf("self:read", "self:write")))
                        }

                        it("제거된 scope는 access token과 refresh token 모두에서 빠진다") {
                            val result = service.execute(reqDto)

                            result.scope shouldBe "self:read"
                            verify {
                                mockOauthRefreshTokenRedisRepository.save(match { it.scopes == setOf("self:read") })
                            }
                        }
                    }

                    context("인가 코드 발급 후 client에서 권한 scope가 모두 제거되었을 때") {
                        val clientWithoutCodeScopes =
                            ClientJpaEntity().apply {
                                id = "test-client"
                                secret = "hashed-secret"
                                redirectUrls = setOf("https://example.com/callback")
                                scopes.add("admin:write")
                            }

                        beforeEach {
                            every { mockClientJpaRepository.findById("test-client") } returns
                                Optional.of(clientWithoutCodeScopes)
                        }

                        it("인가 코드를 폐기하고 InvalidGrant 예외가 발생한다") {
                            val exception =
                                shouldThrow<OAuthException.InvalidGrant> {
                                    service.execute(reqDto)
                                }

                            exception.errorDescription shouldBe "클라이언트의 권한 범위가 변경되었습니다. 다시 로그인해주세요."
                            verify(exactly = 1) { mockOauthCodeRedisRepository.delete(code) }
                            verify(exactly = 0) { mockOauthCodeRedisRepository.claimUsage(any(), any(), any()) }
                            verify(exactly = 0) { mockJwtProvider.generateOauthAccessToken(any(), any(), any(), any()) }
                        }
                    }

                    context("같은 인가 코드의 사용권을 다른 요청이 이미 선점했을 때") {
                        beforeEach {
                            every { mockOauthCodeRedisRepository.claimUsage(any(), any(), any()) } returns false
                        }

                        it("InvalidGrant 예외를 던지고 토큰을 발급하지 않는다") {
                            val exception =
                                shouldThrow<OAuthException.InvalidGrant> {
                                    service.execute(reqDto)
                                }

                            exception.errorDescription shouldBe "이미 사용된 인가 코드입니다."
                            verify(exactly = 0) { mockJwtProvider.generateOauthAccessToken(any(), any(), any(), any()) }
                            verify(exactly = 0) { mockOauthRefreshTokenRedisRepository.save(any()) }
                        }

                        // 사용 표시 키 하나에만 방어를 맡기지 않도록, 재사용이 감지되면 코드 자체도 지운다.
                        it("재사용된 인가 코드를 삭제한다") {
                            shouldThrow<OAuthException.InvalidGrant> {
                                service.execute(reqDto)
                            }

                            verify(exactly = 1) { mockOauthCodeRedisRepository.delete(code) }
                        }
                    }

                    context("사용권을 선점한 뒤 서버 오류로 토큰 발급에 실패했을 때") {
                        beforeEach {
                            every { mockJwtProvider.generateOauthAccessToken(any(), any(), any(), any()) } throws
                                IllegalStateException("token generation failed")
                        }

                        // 토큰이 응답으로 나가지 않았으므로, 선점을 풀어 같은 코드로 다시 시도할 수 있게 한다.
                        it("선점을 해제하고 예외를 그대로 전파한다") {
                            shouldThrow<IllegalStateException> {
                                service.execute(reqDto)
                            }

                            verify(exactly = 1) { mockOauthCodeRedisRepository.releaseUsage("test-code") }
                            verify(exactly = 0) { mockOauthCodeRedisRepository.delete(any()) }
                        }
                    }
                }

                context("code에 scopes가 저장된 신규 flow일 때") {
                    val codeWithScopes =
                        OauthCodeRedisEntity(
                            email = "test@gsm.hs.kr",
                            clientId = "test-client",
                            redirectUri = "https://example.com/callback",
                            codeChallenge = null,
                            codeChallengeMethod = null,
                            scopes = setOf("self:read"),
                            code = "test-code",
                            ttl = 300,
                        )

                    val client =
                        ClientJpaEntity().apply {
                            id = "test-client"
                            secret = "hashed-secret"
                            redirectUrls = setOf("https://example.com/callback")
                            scopes.add("self:read")
                        }

                    val account =
                        AccountJpaEntity().apply {
                            email = "test@gsm.hs.kr"
                            role = AccountRole.USER
                        }

                    val baseSetup = {
                        every { mockOauthCodeRedisRepository.findById("test-code") } returns Optional.of(codeWithScopes)
                        every { mockClientJpaRepository.findById("test-client") } returns Optional.of(client)
                        every { mockPasswordEncoder.matches("test-secret", "hashed-secret") } returns true
                        every { mockAccountJpaRepository.findByEmail("test@gsm.hs.kr") } returns Optional.of(account)
                        every { mockJwtProvider.generateOauthAccessToken(any(), any(), any(), any()) } returns "access-token"
                        every { mockJwtProvider.generateOauthRefreshToken(any(), any(), any()) } returns "refresh-token"
                        every { mockJwtEnvironment.accessTokenExpiration } returns 3600000L
                        every { mockJwtEnvironment.refreshTokenExpiration } returns 2592000000L
                        every { mockOauthRefreshTokenRedisRepository.deleteById(any()) } returns Unit
                        every { mockOauthRefreshTokenRedisRepository.findAllByEmailAndClientId(any(), any()) } returns emptyList()
                        every { mockOauthRefreshTokenRedisRepository.deleteAll(any<Iterable<OauthRefreshTokenRedisEntity>>()) } returns Unit
                        every { mockOauthRefreshTokenRedisRepository.save(any()) } answers { firstArg() }
                        every { mockOauthCodeRedisRepository.delete(any()) } returns Unit
                        every { mockOAuthScopeJpaRepository.findAllByApplicationIdIn(setOf("self")) } returns listOf(mockScopeEntity)
                    }

                    it("reqDto.scope가 null이면 code의 scope로 토큰이 발급된다") {
                        baseSetup()
                        val reqDto =
                            Oauth2TokenReqDto(
                                grantType = "authorization_code",
                                code = "test-code",
                                clientId = "test-client",
                                clientSecret = "test-secret",
                                redirectUri = "https://example.com/callback",
                            )

                        val result = service.execute(reqDto)

                        result.scope shouldBe "self:read"
                    }

                    it("reqDto.scope가 code scope의 부분집합이면 허용된다") {
                        baseSetup()
                        val reqDto =
                            Oauth2TokenReqDto(
                                grantType = "authorization_code",
                                code = "test-code",
                                clientId = "test-client",
                                clientSecret = "test-secret",
                                redirectUri = "https://example.com/callback",
                                scope = setOf("self:read"),
                            )

                        val result = service.execute(reqDto)

                        result.scope shouldBe "self:read"
                    }

                    it("reqDto.scope가 code scope를 초과하면 InvalidScope 예외가 발생한다") {
                        baseSetup()
                        val reqDto =
                            Oauth2TokenReqDto(
                                grantType = "authorization_code",
                                code = "test-code",
                                clientId = "test-client",
                                clientSecret = "test-secret",
                                redirectUri = "https://example.com/callback",
                                scope = setOf("admin:write"),
                            )

                        val exception =
                            shouldThrow<OAuthException.InvalidScope> {
                                service.execute(reqDto)
                            }

                        exception.error shouldBe "invalid_scope"
                        exception.errorDescription shouldBe "요청한 scope가 인가 코드의 scope를 초과합니다."
                    }
                }

                context("PKCE를 사용하는 authorization_code 요청일 때") {
                    val reqDto =
                        Oauth2TokenReqDto(
                            grantType = "authorization_code",
                            code = "test-code",
                            clientId = "test-client",
                            clientSecret = "test-secret",
                            codeVerifier = "wrong-verifier",
                        )

                    val code =
                        OauthCodeRedisEntity(
                            email = "test@gsm.hs.kr",
                            clientId = "test-client",
                            redirectUri = null,
                            codeChallenge = "challenge-hash",
                            codeChallengeMethod = "S256",
                            scopes = setOf("self:read"),
                            code = "test-code",
                            ttl = 300,
                        )

                    val client =
                        ClientJpaEntity().apply {
                            id = "test-client"
                            secret = "hashed-secret"
                        }

                    beforeEach {
                        every { mockOauthCodeRedisRepository.findById("test-code") } returns Optional.of(code)
                        every { mockClientJpaRepository.findById("test-client") } returns Optional.of(client)
                        every { mockPasswordEncoder.matches(any(), any()) } returns true
                    }

                    it("잘못된 code_verifier로 요청하면 400 에러가 발생한다") {
                        val exception =
                            shouldThrow<OAuthException.InvalidGrant> {
                                service.execute(reqDto)
                            }
                        exception.error shouldBe "invalid_grant"
                        exception.errorDescription shouldBe "PKCE 검증에 실패했습니다."
                    }

                    it("검증에 실패하면 인가 코드 사용권을 선점하지 않아 다시 시도할 수 있다") {
                        shouldThrow<OAuthException.InvalidGrant> {
                            service.execute(reqDto)
                        }

                        verify(exactly = 0) { mockOauthCodeRedisRepository.claimUsage(any(), any(), any()) }
                    }
                }

                context("openid scope로 토큰을 요청할 때") {
                    val openidReqDto =
                        Oauth2TokenReqDto(
                            grantType = "authorization_code",
                            code = "openid-code",
                            clientId = "test-client",
                            clientSecret = "test-secret",
                            redirectUri = "https://example.com/callback",
                        )

                    val openidCode =
                        OauthCodeRedisEntity(
                            email = "test@gsm.hs.kr",
                            clientId = "test-client",
                            redirectUri = "https://example.com/callback",
                            codeChallenge = null,
                            codeChallengeMethod = null,
                            scopes = setOf("openid", "self:read"),
                            nonce = "n-0S6_WzA2Mj",
                            code = "openid-code",
                            ttl = 300,
                        )

                    val openidClient =
                        ClientJpaEntity().apply {
                            id = "test-client"
                            secret = "hashed-secret"
                            redirectUrls = setOf("https://example.com/callback")
                            scopes.add("self:read")
                        }

                    val openidAccount =
                        AccountJpaEntity().apply {
                            id = 42L
                            email = "test@gsm.hs.kr"
                            role = AccountRole.USER
                        }

                    beforeEach {
                        every { mockOauthCodeRedisRepository.findById("openid-code") } returns Optional.of(openidCode)
                        every { mockClientJpaRepository.findById("test-client") } returns Optional.of(openidClient)
                        every { mockPasswordEncoder.matches("test-secret", "hashed-secret") } returns true
                        every { mockAccountJpaRepository.findByEmail("test@gsm.hs.kr") } returns Optional.of(openidAccount)
                        every { mockJwtProvider.generateOauthAccessToken(any(), any(), any(), any()) } returns "access-token"
                        every { mockJwtProvider.generateOauthRefreshToken(any(), any(), any()) } returns "refresh-token"
                        every { mockJwtProvider.generateIdToken(any(), any(), any()) } returns "id-token"
                        every { mockJwtEnvironment.accessTokenExpiration } returns 3600000L
                        every { mockJwtEnvironment.refreshTokenExpiration } returns 2592000000L
                        every { mockOauthRefreshTokenRedisRepository.deleteById(any()) } returns Unit
                        every { mockOauthRefreshTokenRedisRepository.findAllByEmailAndClientId(any(), any()) } returns emptyList()
                        every { mockOauthRefreshTokenRedisRepository.deleteAll(any<Iterable<OauthRefreshTokenRedisEntity>>()) } returns Unit
                        every { mockOauthRefreshTokenRedisRepository.save(any()) } answers { firstArg() }
                        every { mockOauthCodeRedisRepository.delete(any()) } returns Unit
                        every { mockOAuthScopeJpaRepository.findAllByApplicationIdIn(setOf("self")) } returns listOf(mockScopeEntity)
                    }

                    it("id_token이 함께 발급된다") {
                        val result = service.execute(openidReqDto)

                        result.idToken shouldBe "id-token"
                    }

                    // sub는 access token, /userinfo와 같은 email을 쓴다.
                    it("sub에 email이, nonce에 요청값이 전달되어야 한다") {
                        val emailSlot = slot<String>()
                        val nonceSlot = slot<String>()
                        every {
                            mockJwtProvider.generateIdToken(capture(emailSlot), any(), capture(nonceSlot))
                        } returns "id-token"

                        service.execute(openidReqDto)

                        emailSlot.captured shouldBe "test@gsm.hs.kr"
                        nonceSlot.captured shouldBe "n-0S6_WzA2Mj"
                    }

                    // openid는 tb_oauth_scope에 없는 프로토콜 지시자다.
                    // DB 조회 대상에 섞이면 "권한 데이터가 잘못되었습니다" 500이 난다.
                    it("openid를 권한 scope로 조회하지 않아야 한다") {
                        val result = service.execute(openidReqDto)

                        result.accessToken shouldBe "access-token"
                        verify(exactly = 0) { mockOAuthScopeJpaRepository.findAllByApplicationIdIn(setOf("openid")) }
                    }

                    it("응답 scope에 openid가 그대로 포함되어야 한다") {
                        val result = service.execute(openidReqDto)

                        result.scope.split(" ").contains("openid") shouldBe true
                    }
                }

                context("grant_type=refresh_token으로 토큰을 요청할 때") {
                    val reqDto =
                        Oauth2TokenReqDto(
                            grantType = "refresh_token",
                            refreshToken = "valid-refresh-token",
                            clientId = "test-client",
                            clientSecret = "test-secret",
                        )

                    val client =
                        ClientJpaEntity().apply {
                            id = "test-client"
                            secret = "hashed-secret"
                            scopes.add("self:read")
                        }

                    val account =
                        AccountJpaEntity().apply {
                            email = "test@gsm.hs.kr"
                            role = AccountRole.USER
                        }

                    val storedToken =
                        OauthRefreshTokenRedisEntity(
                            id = "test@gsm.hs.kr:test-client:family-1",
                            email = "test@gsm.hs.kr",
                            clientId = "test-client",
                            token = "valid-refresh-token",
                            scopes = setOf("self:read"),
                            ttl = 2592000L,
                        )

                    val otherFamilyToken =
                        storedToken.copy(id = "test@gsm.hs.kr:test-client:family-2", token = "other-refresh-token")

                    beforeEach {
                        every { mockJwtProvider.validateToken("valid-refresh-token") } returns true
                        every { mockJwtProvider.getEmailFromToken("valid-refresh-token") } returns "test@gsm.hs.kr"
                        every { mockJwtProvider.getClientIdFromToken("valid-refresh-token") } returns "test-client"
                        every { mockJwtProvider.getFamilyIdFromToken("valid-refresh-token") } returns "family-1"
                        every { mockClientJpaRepository.findById("test-client") } returns Optional.of(client)
                        every { mockPasswordEncoder.matches("test-secret", "hashed-secret") } returns true
                        every { mockOauthRefreshTokenRedisRepository.findById("test@gsm.hs.kr:test-client:family-1") } returns
                            Optional.of(storedToken)
                        every { mockAccountJpaRepository.findByEmail("test@gsm.hs.kr") } returns Optional.of(account)
                        every { mockJwtProvider.generateOauthAccessToken(any(), any(), any(), any()) } returns "new-access-token"
                        every { mockJwtProvider.generateOauthRefreshToken(any(), any(), any()) } returns "new-refresh-token"
                        every { mockJwtEnvironment.accessTokenExpiration } returns 3600000L
                        every { mockJwtEnvironment.refreshTokenExpiration } returns 2592000000L
                        every { mockOauthRefreshTokenRedisRepository.deleteById(any()) } returns Unit
                        every {
                            mockOauthRefreshTokenRedisRepository.findAllByEmailAndClientId("test@gsm.hs.kr", "test-client")
                        } returns listOf(storedToken, otherFamilyToken)
                        every { mockOauthRefreshTokenRedisRepository.deleteAll(any<Iterable<OauthRefreshTokenRedisEntity>>()) } returns Unit
                        every { mockOauthRefreshTokenRedisRepository.save(any()) } answers { firstArg() }
                        every { mockOAuthScopeJpaRepository.findAllByApplicationIdIn(setOf("self")) } returns listOf(mockScopeEntity)
                    }

                    it("새로운 토큰이 발급된다") {
                        val result = service.execute(reqDto)

                        result.accessToken shouldBe "new-access-token"
                        result.tokenType shouldBe "Bearer"
                        result.expiresIn shouldBe 3600L
                        result.refreshToken shouldBe "new-refresh-token"

                        verify(exactly = 1) { mockJwtProvider.validateToken("valid-refresh-token") }
                        verify(exactly = 1) { mockOauthRefreshTokenRedisRepository.save(any()) }
                    }

                    it("같은 family로 회전하고 다른 family는 건드리지 않는다") {
                        service.execute(reqDto)

                        verify(exactly = 1) {
                            mockJwtProvider.generateOauthRefreshToken("test@gsm.hs.kr", "test-client", "family-1")
                        }
                        verify(exactly = 1) {
                            mockOauthRefreshTokenRedisRepository.save(
                                match { it.id == "test@gsm.hs.kr:test-client:family-1" && it.token == "new-refresh-token" },
                            )
                        }
                        verify(exactly = 0) { mockOauthRefreshTokenRedisRepository.deleteById(any()) }
                        verify(exactly = 0) {
                            mockOauthRefreshTokenRedisRepository.deleteAll(any<Iterable<OauthRefreshTokenRedisEntity>>())
                        }
                    }

                    context("refresh token에 familyId가 없을 때") {
                        beforeEach {
                            every { mockJwtProvider.getFamilyIdFromToken("valid-refresh-token") } returns null
                        }

                        it("다시 로그인하도록 InvalidGrant 예외가 발생하고 토큰을 발급하지 않는다") {
                            val exception =
                                shouldThrow<OAuthException.InvalidGrant> {
                                    service.execute(reqDto)
                                }

                            exception.error shouldBe "invalid_grant"
                            verify(exactly = 0) { mockOauthRefreshTokenRedisRepository.save(any()) }
                            verify(exactly = 0) { mockJwtProvider.generateOauthAccessToken(any(), any(), any(), any()) }
                        }
                    }

                    context("family가 이미 폐기되었을 때") {
                        beforeEach {
                            every {
                                mockOauthRefreshTokenRedisRepository.findById("test@gsm.hs.kr:test-client:family-1")
                            } returns Optional.empty()
                        }

                        it("다른 family를 건드리지 않고 InvalidGrant 예외가 발생한다") {
                            shouldThrow<OAuthException.InvalidGrant> {
                                service.execute(reqDto)
                            }

                            verify(exactly = 0) { mockOauthRefreshTokenRedisRepository.deleteById(any()) }
                            verify(exactly = 0) {
                                mockOauthRefreshTokenRedisRepository.deleteAll(any<Iterable<OauthRefreshTokenRedisEntity>>())
                            }
                        }
                    }

                    it("저장된 scope가 그대로 access token에 사용된다") {
                        val result = service.execute(reqDto)

                        result.scope shouldBe "self:read"
                    }

                    it("client에 새 scope가 추가되어도 동의받은 저장된 scope만 사용한다") {
                        val clientWithAddedScope =
                            ClientJpaEntity().apply {
                                id = "test-client"
                                secret = "hashed-secret"
                                scopes.addAll(setOf("self:read", "admin:write"))
                            }
                        every { mockClientJpaRepository.findById("test-client") } returns Optional.of(clientWithAddedScope)

                        val result = service.execute(reqDto)

                        result.scope shouldBe "self:read"
                        verify {
                            mockOauthRefreshTokenRedisRepository.save(match { it.scopes == setOf("self:read") })
                        }
                    }

                    it("저장된 scope에 없는 openid를 요청하면 InvalidScope 예외가 발생한다") {
                        val openidReqDto = reqDto.copy(scope = setOf(OAuthScope.OPENID))

                        val exception =
                            shouldThrow<OAuthException.InvalidScope> {
                                service.execute(openidReqDto)
                            }

                        exception.error shouldBe "invalid_scope"
                        verify(exactly = 0) { mockOauthRefreshTokenRedisRepository.save(any()) }
                    }

                    context("client에서 저장된 scope 일부가 제거되었을 때") {
                        val multiScopeStoredToken =
                            OauthRefreshTokenRedisEntity(
                                id = "test@gsm.hs.kr:test-client:family-1",
                                email = "test@gsm.hs.kr",
                                clientId = "test-client",
                                token = "valid-refresh-token",
                                scopes = setOf("self:read", "self:write"),
                                ttl = 2592000L,
                            )

                        beforeEach {
                            every {
                                mockOauthRefreshTokenRedisRepository.findById("test@gsm.hs.kr:test-client:family-1")
                            } returns Optional.of(multiScopeStoredToken)
                        }

                        it("제거된 scope는 access token과 새 refresh token 모두에서 빠진다") {
                            val result = service.execute(reqDto)

                            result.scope shouldBe "self:read"
                            verify {
                                mockOauthRefreshTokenRedisRepository.save(match { it.scopes == setOf("self:read") })
                            }
                        }

                        it("제거된 scope를 명시적으로 요청하면 InvalidScope 예외가 발생한다") {
                            val removedScopeReqDto = reqDto.copy(scope = setOf("self:write"))

                            val exception =
                                shouldThrow<OAuthException.InvalidScope> {
                                    service.execute(removedScopeReqDto)
                                }

                            exception.error shouldBe "invalid_scope"
                            verify(exactly = 0) { mockOauthRefreshTokenRedisRepository.save(any()) }
                        }

                        it("남은 scope와 제거된 scope를 섞어 요청해도 InvalidScope 예외가 발생한다") {
                            val mixedScopeReqDto = reqDto.copy(scope = setOf("self:read", "self:write"))

                            val exception =
                                shouldThrow<OAuthException.InvalidScope> {
                                    service.execute(mixedScopeReqDto)
                                }

                            exception.error shouldBe "invalid_scope"
                            verify(exactly = 0) { mockOauthRefreshTokenRedisRepository.save(any()) }
                        }
                    }

                    context("client에서 저장된 scope가 모두 제거되었을 때") {
                        val clientWithoutStoredScopes =
                            ClientJpaEntity().apply {
                                id = "test-client"
                                secret = "hashed-secret"
                                scopes.add("admin:write")
                            }

                        beforeEach {
                            every { mockClientJpaRepository.findById("test-client") } returns
                                Optional.of(clientWithoutStoredScopes)
                        }

                        it("모든 family를 폐기하고 다시 로그인하도록 InvalidGrant 예외가 발생한다") {
                            val exception =
                                shouldThrow<OAuthException.InvalidGrant> {
                                    service.execute(reqDto)
                                }

                            exception.error shouldBe "invalid_grant"
                            exception.errorDescription shouldBe "클라이언트의 권한 범위가 변경되었습니다. 다시 로그인해주세요."
                            verify(exactly = 1) {
                                mockOauthRefreshTokenRedisRepository.deleteAll(listOf(storedToken, otherFamilyToken))
                            }
                            verify(exactly = 0) { mockOauthRefreshTokenRedisRepository.save(any()) }
                            verify(exactly = 0) { mockJwtProvider.generateOauthAccessToken(any(), any(), any(), any()) }
                            verify(exactly = 0) { mockOAuthScopeJpaRepository.findAllByApplicationIdIn(any()) }
                        }

                        it("저장된 scope에 openid가 함께 있어도 InvalidGrant 예외가 발생한다") {
                            val openidStoredToken =
                                OauthRefreshTokenRedisEntity(
                                    id = "test@gsm.hs.kr:test-client:family-1",
                                    email = "test@gsm.hs.kr",
                                    clientId = "test-client",
                                    token = "valid-refresh-token",
                                    scopes = setOf(OAuthScope.OPENID, "self:read"),
                                    ttl = 2592000L,
                                )
                            every {
                                mockOauthRefreshTokenRedisRepository.findById("test@gsm.hs.kr:test-client:family-1")
                            } returns Optional.of(openidStoredToken)

                            val exception =
                                shouldThrow<OAuthException.InvalidGrant> {
                                    service.execute(reqDto)
                                }

                            exception.errorDescription shouldBe "클라이언트의 권한 범위가 변경되었습니다. 다시 로그인해주세요."
                            verify(exactly = 1) {
                                mockOauthRefreshTokenRedisRepository.deleteAll(listOf(storedToken, otherFamilyToken))
                            }
                            verify(exactly = 0) { mockOauthRefreshTokenRedisRepository.save(any()) }
                        }
                    }

                    context("저장된 scope에 openid가 포함되어 있을 때") {
                        val openidStoredToken =
                            OauthRefreshTokenRedisEntity(
                                id = "test@gsm.hs.kr:test-client:family-1",
                                email = "test@gsm.hs.kr",
                                clientId = "test-client",
                                token = "valid-refresh-token",
                                scopes = setOf(OAuthScope.OPENID, "self:read"),
                                ttl = 2592000L,
                            )

                        beforeEach {
                            every {
                                mockOauthRefreshTokenRedisRepository.findById("test@gsm.hs.kr:test-client:family-1")
                            } returns Optional.of(openidStoredToken)
                        }

                        it("client scope에 openid가 없어도 openid를 유지한다") {
                            val result = service.execute(reqDto)

                            result.scope.split(" ").toSet() shouldBe setOf(OAuthScope.OPENID, "self:read")
                            verify {
                                mockOauthRefreshTokenRedisRepository.save(
                                    match { it.scopes == setOf(OAuthScope.OPENID, "self:read") },
                                )
                            }
                        }
                    }

                    context("저장된 scope가 openid뿐일 때") {
                        val openidOnlyStoredToken =
                            OauthRefreshTokenRedisEntity(
                                id = "test@gsm.hs.kr:test-client:family-1",
                                email = "test@gsm.hs.kr",
                                clientId = "test-client",
                                token = "valid-refresh-token",
                                scopes = setOf(OAuthScope.OPENID),
                                ttl = 2592000L,
                            )

                        beforeEach {
                            every {
                                mockOauthRefreshTokenRedisRepository.findById("test@gsm.hs.kr:test-client:family-1")
                            } returns Optional.of(openidOnlyStoredToken)
                            every { mockOAuthScopeJpaRepository.findAllByApplicationIdIn(emptySet()) } returns emptyList()
                        }

                        it("client scope와 무관하게 openid로 정상 재발급된다") {
                            val result = service.execute(reqDto)

                            result.accessToken shouldBe "new-access-token"
                            result.scope shouldBe OAuthScope.OPENID
                            verify {
                                mockOauthRefreshTokenRedisRepository.save(match { it.scopes == setOf(OAuthScope.OPENID) })
                            }
                        }
                    }

                    context("저장된 refresh token과 요청한 refresh token이 다를 때") {
                        val rotatedStoredToken = storedToken.copy(token = "rotated-refresh-token")

                        beforeEach {
                            every {
                                mockOauthRefreshTokenRedisRepository.findById("test@gsm.hs.kr:test-client:family-1")
                            } returns Optional.of(rotatedStoredToken)
                        }

                        it("해당 family만 폐기하고 InvalidGrant 예외가 발생한다") {
                            val exception =
                                shouldThrow<OAuthException.InvalidGrant> {
                                    service.execute(reqDto)
                                }

                            exception.error shouldBe "invalid_grant"
                            verify(exactly = 1) {
                                mockOauthRefreshTokenRedisRepository.deleteById("test@gsm.hs.kr:test-client:family-1")
                            }
                            verify(exactly = 0) {
                                mockOauthRefreshTokenRedisRepository.deleteAll(any<Iterable<OauthRefreshTokenRedisEntity>>())
                            }
                            verify(exactly = 0) { mockOauthRefreshTokenRedisRepository.save(any()) }
                        }
                    }

                    context("scope 파라미터를 지정한 경우") {
                        val multiScopeStoredToken =
                            OauthRefreshTokenRedisEntity(
                                id = "test@gsm.hs.kr:test-client:family-1",
                                email = "test@gsm.hs.kr",
                                clientId = "test-client",
                                token = "valid-refresh-token",
                                scopes = setOf("self:read", "self:write"),
                                ttl = 2592000L,
                            )
                        val multiScopeClient =
                            ClientJpaEntity().apply {
                                id = "test-client"
                                secret = "hashed-secret"
                                scopes.addAll(setOf("self:read", "self:write"))
                            }

                        beforeEach {
                            every {
                                mockOauthRefreshTokenRedisRepository.findById("test@gsm.hs.kr:test-client:family-1")
                            } returns Optional.of(multiScopeStoredToken)
                            every { mockClientJpaRepository.findById("test-client") } returns Optional.of(multiScopeClient)
                        }

                        it("reqDto.scope가 storedToken scope의 부분집합이면 허용된다") {
                            val downscopedReqDto =
                                Oauth2TokenReqDto(
                                    grantType = "refresh_token",
                                    refreshToken = "valid-refresh-token",
                                    clientId = "test-client",
                                    clientSecret = "test-secret",
                                    scope = setOf("self:read"),
                                )

                            val result = service.execute(downscopedReqDto)

                            result.scope shouldBe "self:read"
                            verify {
                                mockOauthRefreshTokenRedisRepository.save(
                                    match { it.scopes == setOf("self:read", "self:write") },
                                )
                            }
                        }

                        it("reqDto.scope가 storedToken scope를 초과하면 InvalidScope 예외가 발생한다") {
                            val overscopedReqDto =
                                Oauth2TokenReqDto(
                                    grantType = "refresh_token",
                                    refreshToken = "valid-refresh-token",
                                    clientId = "test-client",
                                    clientSecret = "test-secret",
                                    scope = setOf("self:read", "admin:write"),
                                )

                            val exception =
                                shouldThrow<OAuthException.InvalidScope> {
                                    service.execute(overscopedReqDto)
                                }

                            exception.error shouldBe "invalid_scope"
                            exception.errorDescription shouldBe "재발급 요청한 권한 범위가 기존 권한 범위를 초과합니다."
                        }
                    }

                    context("학생 계정에 해소되지 않은 정보 수정 요청이 있을 때") {
                        val studentAccount =
                            AccountJpaEntity().apply {
                                email = "test@gsm.hs.kr"
                                role = AccountRole.USER
                                objectType = AccountObjectType.STUDENT
                                objectId = 210L
                            }

                        beforeEach {
                            every { mockAccountJpaRepository.findByEmail("test@gsm.hs.kr") } returns Optional.of(studentAccount)
                            every { mockStudentDataEditRequestJpaRepository.findByStudentId(210L) } returns
                                Optional.of(StudentDataEditRequestJpaEntity())
                        }

                        it("정보 수정을 우회하지 않도록 모든 family를 폐기하고 InvalidGrant 예외가 발생한다") {
                            val exception =
                                shouldThrow<OAuthException.InvalidGrant> {
                                    service.execute(reqDto)
                                }

                            exception.error shouldBe "invalid_grant"
                            verify(exactly = 1) {
                                mockOauthRefreshTokenRedisRepository.deleteAll(listOf(storedToken, otherFamilyToken))
                            }
                            verify(exactly = 0) { mockOauthRefreshTokenRedisRepository.save(any()) }
                            verify(exactly = 0) { mockJwtProvider.generateOauthAccessToken(any(), any(), any(), any()) }
                        }
                    }

                    context("학생 계정에 정보 수정 요청이 없을 때") {
                        val studentAccount =
                            AccountJpaEntity().apply {
                                email = "test@gsm.hs.kr"
                                role = AccountRole.USER
                                objectType = AccountObjectType.STUDENT
                                objectId = 210L
                            }

                        beforeEach {
                            every { mockAccountJpaRepository.findByEmail("test@gsm.hs.kr") } returns Optional.of(studentAccount)
                            every { mockStudentDataEditRequestJpaRepository.findByStudentId(210L) } returns Optional.empty()
                        }

                        it("새로운 토큰이 발급된다") {
                            val result = service.execute(reqDto)

                            result.accessToken shouldBe "new-access-token"
                            result.refreshToken shouldBe "new-refresh-token"
                        }
                    }
                }

                context("grant_type=client_credentials로 토큰을 요청할 때") {
                    val reqDto =
                        Oauth2TokenReqDto(
                            grantType = "client_credentials",
                            clientId = "test-client",
                            clientSecret = "test-secret",
                            scope = setOf("self:read"),
                        )

                    val client =
                        ClientJpaEntity().apply {
                            id = "test-client"
                            secret = "hashed-secret"
                            scopes.add("self:read")
                        }

                    beforeEach {
                        every { mockClientJpaRepository.findById("test-client") } returns Optional.of(client)
                        every { mockPasswordEncoder.matches("test-secret", "hashed-secret") } returns true
                        every { mockJwtProvider.generateClientCredentialsAccessToken(any(), any()) } returns "client-access-token"
                        every { mockJwtEnvironment.accessTokenExpiration } returns 3600000L
                        every { mockOAuthScopeJpaRepository.findAllByApplicationIdIn(setOf("self")) } returns listOf(mockScopeEntity)
                    }

                    it("refresh_token 없이 access_token만 발급된다") {
                        val result = service.execute(reqDto)

                        result.accessToken shouldBe "client-access-token"
                        result.tokenType shouldBe "Bearer"
                        result.expiresIn shouldBe 3600L
                        result.refreshToken shouldBe null

                        verify(exactly = 1) {
                            mockJwtProvider.generateClientCredentialsAccessToken(
                                "test-client",
                                setOf(OAuthScope("self", "read", "내 정보 조회")),
                            )
                        }
                        verify(exactly = 0) { mockJwtProvider.generateOauthRefreshToken(any(), any(), any()) }
                    }

                    it("scope를 생략하면 opt-in scope를 포함한 client의 허용 scope가 모두 부여된다") {
                        // Given
                        val clubReadScopeEntity =
                            OAuthScopeJpaEntity().apply {
                                scopeName = OAuthScope.CLUB_READ
                                description = "동아리 정보 조회"
                                application = mockApplication
                            }
                        val clientWithOptInScope =
                            ClientJpaEntity().apply {
                                id = "test-client"
                                secret = "hashed-secret"
                                scopes.addAll(listOf("self:read", "self:club_read"))
                            }
                        every { mockClientJpaRepository.findById("test-client") } returns Optional.of(clientWithOptInScope)
                        every { mockOAuthScopeJpaRepository.findAllByApplicationIdIn(setOf("self")) } returns
                            listOf(mockScopeEntity, clubReadScopeEntity)

                        // When
                        val result = service.execute(reqDto.copy(scope = null))

                        // Then
                        result.scope.split(" ").toSet() shouldBe setOf("self:read", "self:club_read")
                    }
                }

                context("지원하지 않는 grant_type으로 요청하면") {
                    val reqDto = Oauth2TokenReqDto(grantType = "password")

                    it("UnsupportedGrantType 에러가 발생한다") {
                        val exception =
                            shouldThrow<OAuthException.UnsupportedGrantType> {
                                service.execute(reqDto)
                            }
                        exception.error shouldBe "unsupported_grant_type"
                    }
                }

                context("필수 파라미터가 누락되면") {
                    val reqDto =
                        Oauth2TokenReqDto(
                            grantType = "authorization_code",
                            code = null,
                            clientId = "test-client",
                            clientSecret = "test-secret",
                        )

                    it("InvalidRequest 에러가 발생한다") {
                        val exception =
                            shouldThrow<OAuthException.InvalidRequest> {
                                service.execute(reqDto)
                            }
                        exception.error shouldBe "invalid_request"
                        exception.errorDescription shouldBe "code 파라미터가 필요합니다."
                    }
                }
            }
        }
    })
