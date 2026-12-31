package team.themoment.datagsm.oauth.authorization.domain.oauth.service

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.springframework.context.ApplicationEventPublisher
import org.springframework.http.HttpStatus
import org.springframework.security.crypto.password.PasswordEncoder
import team.themoment.datagsm.common.domain.account.entity.AccountJpaEntity
import team.themoment.datagsm.common.domain.account.entity.constant.AccountObjectType
import team.themoment.datagsm.common.domain.account.entity.constant.AccountStatus
import team.themoment.datagsm.common.domain.account.repository.AccountJpaRepository
import team.themoment.datagsm.common.domain.client.entity.ClientJpaEntity
import team.themoment.datagsm.common.domain.client.repository.ClientJpaRepository
import team.themoment.datagsm.common.domain.club.entity.ClubJpaEntity
import team.themoment.datagsm.common.domain.club.repository.ClubJpaRepository
import team.themoment.datagsm.common.domain.mfa.entity.MfaLoginRedisEntity
import team.themoment.datagsm.common.domain.mfa.entity.TrustedDeviceRedisEntity
import team.themoment.datagsm.common.domain.mfa.repository.MfaLoginRedisRepository
import team.themoment.datagsm.common.domain.mfa.repository.TrustedDeviceRedisRepository
import team.themoment.datagsm.common.domain.oauth.dto.internal.StudentDataEditInput
import team.themoment.datagsm.common.domain.oauth.dto.request.OauthAuthorizeSubmitReqDto
import team.themoment.datagsm.common.domain.oauth.entity.IdpSessionHandoffRedisEntity
import team.themoment.datagsm.common.domain.oauth.entity.IdpSessionRedisEntity
import team.themoment.datagsm.common.domain.oauth.entity.OauthAuthorizeStateRedisEntity
import team.themoment.datagsm.common.domain.oauth.entity.OauthConsentJpaEntity
import team.themoment.datagsm.common.domain.oauth.exception.OAuthException
import team.themoment.datagsm.common.domain.oauth.repository.IdpSessionHandoffRedisRepository
import team.themoment.datagsm.common.domain.oauth.repository.IdpSessionRedisRepository
import team.themoment.datagsm.common.domain.oauth.repository.OauthAuthorizeStateRedisRepository
import team.themoment.datagsm.common.domain.oauth.repository.OauthConsentJpaRepository
import team.themoment.datagsm.common.domain.student.entity.StudentDataEditRequestJpaEntity
import team.themoment.datagsm.common.domain.student.entity.StudentJpaEntity
import team.themoment.datagsm.common.domain.student.entity.constant.Sex
import team.themoment.datagsm.common.domain.student.repository.StudentDataEditRequestJpaRepository
import team.themoment.datagsm.common.domain.student.repository.StudentJpaRepository
import team.themoment.datagsm.common.global.data.OauthEnvironment
import team.themoment.datagsm.common.global.dto.internal.RateLimitConsumeResult
import team.themoment.datagsm.oauth.authorization.domain.oauth.component.OauthLoginCompleter
import team.themoment.datagsm.oauth.authorization.domain.oauth.component.StudentDataEditResolver
import team.themoment.datagsm.oauth.authorization.domain.oauth.service.IssueAuthorizationCodeService
import team.themoment.datagsm.oauth.authorization.domain.oauth.service.impl.CompleteOauthAuthorizeFlowServiceImpl
import team.themoment.datagsm.oauth.authorization.global.data.MfaEnvironment
import team.themoment.datagsm.oauth.authorization.global.security.annotation.PasswordResetRateLimitType
import team.themoment.datagsm.oauth.authorization.global.security.service.OAuthClientRateLimitService
import team.themoment.datagsm.oauth.authorization.global.security.service.PasswordResetRateLimitService
import team.themoment.sdk.exception.ExpectedException
import java.security.MessageDigest
import java.util.Optional

class CompleteOauthAuthorizeFlowServiceTest :
    DescribeSpec({

        val mockAccountJpaRepository = mockk<AccountJpaRepository>()
        val mockStudentJpaRepository = mockk<StudentJpaRepository>()
        val mockClubJpaRepository = mockk<ClubJpaRepository>()
        val mockStudentDataEditRequestJpaRepository = mockk<StudentDataEditRequestJpaRepository>(relaxed = true)
        val mockOauthAuthorizeStateRedisRepository = mockk<OauthAuthorizeStateRedisRepository>(relaxed = true)
        val mockIdpSessionRedisRepository = mockk<IdpSessionRedisRepository>(relaxed = true)
        val mockIdpSessionHandoffRedisRepository = mockk<IdpSessionHandoffRedisRepository>(relaxed = true)
        val mockOauthConsentJpaRepository = mockk<OauthConsentJpaRepository>(relaxed = true)
        val mockClientJpaRepository = mockk<ClientJpaRepository>()
        val mockIssueAuthorizationCodeService = mockk<IssueAuthorizationCodeService>()
        val mockPasswordEncoder = mockk<PasswordEncoder>()
        val mockOauthEnvironment = mockk<OauthEnvironment>()
        val mockOauthClientRateLimitService = mockk<OAuthClientRateLimitService>()
        val mockApplicationEventPublisher = mockk<ApplicationEventPublisher>(relaxed = true)
        val mockPasswordResetRateLimitService = mockk<PasswordResetRateLimitService>(relaxUnitFun = true)

        val mockTrustedDeviceRedisRepository = mockk<TrustedDeviceRedisRepository>()
        val mockMfaLoginRedisRepository = mockk<MfaLoginRedisRepository>()
        val mockMfaEnvironment = mockk<MfaEnvironment>()

        // 완료 처리는 실제 컴포넌트를 태워, 추가 인증 전에 무엇이 남는지까지 이 테스트에서 검증한다.
        val studentDataEditResolver =
            StudentDataEditResolver(
                mockStudentJpaRepository,
                mockClubJpaRepository,
                mockStudentDataEditRequestJpaRepository,
                mockApplicationEventPublisher,
            )
        val oauthLoginCompleter =
            OauthLoginCompleter(
                studentDataEditResolver,
                mockOauthAuthorizeStateRedisRepository,
                mockIdpSessionRedisRepository,
                mockIdpSessionHandoffRedisRepository,
                mockOauthConsentJpaRepository,
                mockClientJpaRepository,
                mockIssueAuthorizationCodeService,
                mockOauthEnvironment,
            )

        val completeOauthAuthorizeFlowService =
            CompleteOauthAuthorizeFlowServiceImpl(
                mockAccountJpaRepository,
                mockOauthAuthorizeStateRedisRepository,
                mockTrustedDeviceRedisRepository,
                mockMfaLoginRedisRepository,
                studentDataEditResolver,
                oauthLoginCompleter,
                mockPasswordEncoder,
                mockOauthEnvironment,
                mockMfaEnvironment,
                mockOauthClientRateLimitService,
                mockPasswordResetRateLimitService,
            )

        // client를 찾지 못하면 기존과 같이 상태에 저장된 scope를 그대로 기록한다.
        beforeEach {
            every { mockClientJpaRepository.findById(any()) } returns Optional.empty()
            every { mockMfaEnvironment.enabled } returns false
        }

        afterEach {
            clearAllMocks()
        }

        describe("CompleteOauthAuthorizeFlowService 클래스의") {
            describe("execute 메서드는") {

                val testEmail = "user@gsm.hs.kr"
                val testToken = "test-token-123"
                val testClientId = "client-123"
                val testRedirectUri = "https://example.com/callback"
                val testIssuerUrl = "https://oauth.example.com"
                val codeExpirationSeconds = 300L
                val idpSessionExpirationSeconds = 28800L
                val idpSessionHandoffExpirationSeconds = 60L

                val mockAccount =
                    AccountJpaEntity().apply {
                        id = 1L
                        email = testEmail
                        password = "hashedPassword"
                    }

                beforeEach {
                    every { mockOauthEnvironment.codeExpirationSeconds } returns codeExpirationSeconds
                    every { mockOauthEnvironment.issuerUrl } returns testIssuerUrl
                    every { mockOauthEnvironment.idpSessionExpirationSeconds } returns idpSessionExpirationSeconds
                    every { mockOauthEnvironment.idpSessionHandoffExpirationSeconds } returns idpSessionHandoffExpirationSeconds
                    every { mockOauthClientRateLimitService.tryConsumeAndReturnRemaining(any()) } returns
                        RateLimitConsumeResult(consumed = true, remainingTokens = 299, secondsToWaitForRefill = 0)
                    every { mockPasswordResetRateLimitService.tryConsume(any(), any()) } returns
                        RateLimitConsumeResult(consumed = true, remainingTokens = 9, secondsToWaitForRefill = 0)
                }

                context("유효한 토큰과 인증 정보가 주어졌을 때") {
                    val reqDto =
                        OauthAuthorizeSubmitReqDto(
                            email = testEmail,
                            password = "password123!",
                            token = testToken,
                        )

                    val mockStateEntity =
                        OauthAuthorizeStateRedisEntity(
                            token = testToken,
                            clientId = testClientId,
                            redirectUri = testRedirectUri,
                            state = "random-state",
                            codeChallenge = "challenge",
                            codeChallengeMethod = "S256",
                            scopes = setOf("self:read"),
                            ttl = 600,
                        )

                    val issuedRedirectUrl = "$testRedirectUri?code=test-code&state=random-state"
                    val sessionSlot = slot<IdpSessionRedisEntity>()
                    val handoffSlot = slot<IdpSessionHandoffRedisEntity>()

                    beforeEach {
                        every { mockOauthAuthorizeStateRedisRepository.findById(testToken) } returns Optional.of(mockStateEntity)
                        every { mockAccountJpaRepository.findByEmail(testEmail) } returns Optional.of(mockAccount)
                        every { mockPasswordEncoder.matches("password123!", mockAccount.password) } returns true
                        every {
                            mockIssueAuthorizationCodeService.execute(any(), any(), any(), any(), any(), any(), any())
                        } returns issuedRedirectUrl
                        every { mockIdpSessionRedisRepository.save(capture(sessionSlot)) } answers { firstArg() }
                        every { mockIdpSessionHandoffRedisRepository.save(capture(handoffSlot)) } answers { firstArg() }
                        every { mockOauthConsentJpaRepository.findIdByAccountIdAndClientId(any(), any()) } returns 7L
                    }

                    it("세션 핸드오프 URL로 302 리다이렉트되어야 한다") {
                        val response = completeOauthAuthorizeFlowService.execute(reqDto)

                        response.statusCode shouldBe HttpStatus.FOUND
                        response.headers.location shouldNotBe null

                        val redirectUrl = response.headers.location?.toString() ?: ""
                        redirectUrl shouldStartWith "$testIssuerUrl/v1/oauth/authorize/session"
                        redirectUrl shouldContain "ticket="
                        redirectUrl shouldContain "verifier="
                    }

                    it("verifier는 평문이 아닌 해시로만 저장되어야 한다") {
                        val response = completeOauthAuthorizeFlowService.execute(reqDto)

                        val redirectUrl = response.headers.location?.toString() ?: ""
                        val verifier =
                            redirectUrl
                                .substringAfter("verifier=")
                                .substringBefore("&")

                        verifier.isNotBlank() shouldBe true
                        handoffSlot.captured.verifierHash shouldNotBe verifier
                        handoffSlot.captured.verifierHash shouldBe sha256Hex(verifier)
                    }

                    it("티켓과 verifier는 서로 다른 값이어야 한다") {
                        val response = completeOauthAuthorizeFlowService.execute(reqDto)

                        val redirectUrl = response.headers.location?.toString() ?: ""
                        val ticket = redirectUrl.substringAfter("ticket=").substringBefore("&")
                        val verifier = redirectUrl.substringAfter("verifier=").substringBefore("&")

                        ticket shouldNotBe verifier
                    }

                    it("Authorization Code 발급이 위임되어야 한다") {
                        completeOauthAuthorizeFlowService.execute(reqDto)

                        verify(exactly = 1) {
                            mockIssueAuthorizationCodeService.execute(
                                testEmail,
                                testClientId,
                                testRedirectUri,
                                "random-state",
                                "challenge",
                                "S256",
                                setOf("self:read"),
                            )
                        }
                    }

                    it("IdP 세션이 생성되고 핸드오프 티켓에 연결되어야 한다") {
                        completeOauthAuthorizeFlowService.execute(reqDto)

                        sessionSlot.captured.email shouldBe testEmail
                        sessionSlot.captured.ttl shouldBe idpSessionExpirationSeconds

                        handoffSlot.captured.sessionId shouldBe sessionSlot.captured.sessionId
                        handoffSlot.captured.redirectUrl shouldBe issuedRedirectUrl
                        handoffSlot.captured.clientId shouldBe testClientId
                        handoffSlot.captured.ttl shouldBe idpSessionHandoffExpirationSeconds
                    }

                    // 조회 후 insert는 동시 로그인 시 둘 다 "없음"을 보고 insert해 제약 위반이 난다.
                    // 이 시점엔 code와 세션이 이미 Redis에 있어 롤백되지 않으므로,
                    // 애플리케이션 재시도가 아니라 원자적 upsert로 처리한다.
                    it("동의 기록은 조회 후 분기가 아닌 원자적 upsert로 저장되어야 한다") {
                        val response = completeOauthAuthorizeFlowService.execute(reqDto)

                        response.statusCode shouldBe HttpStatus.FOUND
                        verify(exactly = 1) { mockOauthConsentJpaRepository.upsertConsent(1L, testClientId) }
                        verify(exactly = 0) {
                            mockOauthConsentJpaRepository.saveAndFlush(any<OauthConsentJpaEntity>())
                        }
                    }

                    it("요청한 scope가 동의 기록으로 저장되어야 한다") {
                        val scopeSlot = mutableListOf<String>()
                        every {
                            mockOauthConsentJpaRepository.addScopeIfAbsent(7L, capture(scopeSlot))
                        } returns Unit

                        completeOauthAuthorizeFlowService.execute(reqDto)

                        verify(exactly = 1) { mockOauthConsentJpaRepository.upsertConsent(1L, testClientId) }
                        scopeSlot.toSet() shouldBe setOf("self:read")
                    }

                    it("로그인 도중 client에서 제거된 scope는 동의 기록에 남지 않아야 한다") {
                        val scopeSlot = mutableListOf<String>()
                        every {
                            mockOauthConsentJpaRepository.addScopeIfAbsent(7L, capture(scopeSlot))
                        } returns Unit
                        every { mockClientJpaRepository.findById(testClientId) } returns
                            Optional.of(
                                ClientJpaEntity().apply {
                                    id = testClientId
                                    scopes.add("self:write")
                                },
                            )

                        completeOauthAuthorizeFlowService.execute(reqDto)

                        verify(exactly = 1) { mockOauthConsentJpaRepository.upsertConsent(1L, testClientId) }
                        scopeSlot.shouldBeEmpty()
                    }

                    it("Redis에서 인증 상태가 삭제되어야 한다") {
                        completeOauthAuthorizeFlowService.execute(reqDto)

                        verify(exactly = 1) { mockOauthAuthorizeStateRedisRepository.deleteById(testToken) }
                    }

                    // 한도는 비밀번호 대입을 막기 위한 것이라, 비밀번호가 맞은 시도는 되돌려 실패만 남긴다.
                    it("비밀번호가 맞으면 차감한 로그인 시도를 되돌려야 한다") {
                        completeOauthAuthorizeFlowService.execute(reqDto)

                        verify(exactly = 1) { mockPasswordResetRateLimitService.tryConsume(testEmail, PasswordResetRateLimitType.LOGIN) }
                        verify(exactly = 1) { mockPasswordResetRateLimitService.refund(testEmail, PasswordResetRateLimitType.LOGIN) }
                    }
                }

                context("로그인 시도 한도를 소진한 계정으로 요청할 때") {
                    val reqDto =
                        OauthAuthorizeSubmitReqDto(
                            email = testEmail,
                            password = "password123!",
                            token = testToken,
                        )

                    beforeEach {
                        every { mockOauthAuthorizeStateRedisRepository.findById(testToken) } returns
                            Optional.of(
                                OauthAuthorizeStateRedisEntity(
                                    token = testToken,
                                    clientId = testClientId,
                                    redirectUri = testRedirectUri,
                                    state = null,
                                    codeChallenge = null,
                                    codeChallengeMethod = null,
                                    scopes = setOf("self:read"),
                                    ttl = 600,
                                ),
                            )
                        every { mockPasswordResetRateLimitService.tryConsume(any(), any()) } returns
                            RateLimitConsumeResult(consumed = false, remainingTokens = 0, secondsToWaitForRefill = 600)
                    }

                    it("비밀번호 검증 없이 429 예외가 발생해야 한다") {
                        val exception =
                            shouldThrow<ExpectedException> {
                                completeOauthAuthorizeFlowService.execute(reqDto)
                            }

                        exception.statusCode shouldBe HttpStatus.TOO_MANY_REQUESTS
                        verify(exactly = 0) { mockAccountJpaRepository.findByEmail(any()) }
                        verify(exactly = 0) { mockPasswordEncoder.matches(any(), any()) }
                    }
                }

                context("토큰이 유효하지 않거나 만료되었을 때") {
                    val reqDto =
                        OauthAuthorizeSubmitReqDto(
                            email = testEmail,
                            password = "password123!",
                            token = "invalid-token",
                        )

                    beforeEach {
                        every { mockOauthAuthorizeStateRedisRepository.findById("invalid-token") } returns Optional.empty()
                    }

                    it("InvalidRequest 예외가 발생해야 한다") {
                        val exception =
                            shouldThrow<OAuthException.InvalidRequest> {
                                completeOauthAuthorizeFlowService.execute(reqDto)
                            }

                        exception.errorDescription shouldBe "인증 토큰이 유효하지 않거나 만료되었습니다. 다시 시도해주세요."

                        // 유효한 state 없이 보낸 요청이 남의 계정 한도를 깎을 수 있으면 안 된다.
                        verify(exactly = 0) { mockPasswordResetRateLimitService.tryConsume(any(), any()) }
                        verify(exactly = 0) { mockAccountJpaRepository.findByEmail(any()) }
                        verify(exactly = 0) { mockIssueAuthorizationCodeService.execute(any(), any(), any(), any(), any(), any(), any()) }
                    }
                }

                context("존재하지 않는 이메일이 주어졌을 때") {
                    val reqDto =
                        OauthAuthorizeSubmitReqDto(
                            email = "invalid@gsm.hs.kr",
                            password = "password123!",
                            token = testToken,
                        )

                    val mockStateEntity =
                        OauthAuthorizeStateRedisEntity(
                            token = testToken,
                            clientId = testClientId,
                            redirectUri = testRedirectUri,
                            state = "random-state",
                            codeChallenge = "challenge",
                            codeChallengeMethod = "S256",
                            scopes = setOf("self:read"),
                            ttl = 600,
                        )

                    beforeEach {
                        every { mockOauthAuthorizeStateRedisRepository.findById(testToken) } returns Optional.of(mockStateEntity)
                        every { mockAccountJpaRepository.findByEmail("invalid@gsm.hs.kr") } returns Optional.empty()
                    }

                    it("ExpectedException 예외가 발생해야 한다") {
                        val exception =
                            shouldThrow<ExpectedException> {
                                completeOauthAuthorizeFlowService.execute(reqDto)
                            }

                        exception.message shouldBe "이메일 또는 비밀번호가 일치하지 않습니다."
                        exception.statusCode shouldBe HttpStatus.UNAUTHORIZED

                        verify(exactly = 0) { mockIssueAuthorizationCodeService.execute(any(), any(), any(), any(), any(), any(), any()) }
                    }
                }

                context("비밀번호가 일치하지 않을 때") {
                    val reqDto =
                        OauthAuthorizeSubmitReqDto(
                            email = testEmail,
                            password = "wrongPassword",
                            token = testToken,
                        )

                    val mockStateEntity =
                        OauthAuthorizeStateRedisEntity(
                            token = testToken,
                            clientId = testClientId,
                            redirectUri = testRedirectUri,
                            state = "random-state",
                            codeChallenge = "challenge",
                            codeChallengeMethod = "S256",
                            scopes = setOf("self:read"),
                            ttl = 600,
                        )

                    beforeEach {
                        every { mockOauthAuthorizeStateRedisRepository.findById(testToken) } returns Optional.of(mockStateEntity)
                        every { mockAccountJpaRepository.findByEmail(testEmail) } returns Optional.of(mockAccount)
                        every { mockPasswordEncoder.matches("wrongPassword", mockAccount.password) } returns false
                    }

                    it("ExpectedException 예외가 발생해야 한다") {
                        val exception =
                            shouldThrow<ExpectedException> {
                                completeOauthAuthorizeFlowService.execute(reqDto)
                            }

                        exception.message shouldBe "이메일 또는 비밀번호가 일치하지 않습니다."
                        exception.statusCode shouldBe HttpStatus.UNAUTHORIZED

                        verify(exactly = 0) { mockIssueAuthorizationCodeService.execute(any(), any(), any(), any(), any(), any(), any()) }
                    }

                    it("실패한 시도로 남기고 되돌리지 않아야 한다") {
                        shouldThrow<ExpectedException> {
                            completeOauthAuthorizeFlowService.execute(reqDto)
                        }

                        verify(exactly = 1) { mockPasswordResetRateLimitService.tryConsume(testEmail, PasswordResetRateLimitType.LOGIN) }
                        verify(exactly = 0) { mockPasswordResetRateLimitService.refund(any(), any()) }
                    }
                }

                context("gsm.hs.kr 도메인이 아닌 이메일이 주어졌을 때") {
                    val reqDto =
                        OauthAuthorizeSubmitReqDto(
                            email = "outsider@gmail.com",
                            password = "password123!",
                            token = testToken,
                        )

                    val mockStateEntity =
                        OauthAuthorizeStateRedisEntity(
                            token = testToken,
                            clientId = testClientId,
                            redirectUri = testRedirectUri,
                            state = "random-state",
                            codeChallenge = "challenge",
                            codeChallengeMethod = "S256",
                            scopes = setOf("self:read"),
                            ttl = 600,
                        )

                    beforeEach {
                        every { mockOauthAuthorizeStateRedisRepository.findById(testToken) } returns Optional.of(mockStateEntity)
                    }

                    it("계정 조회 없이 ExpectedException 예외가 발생해야 한다") {
                        val exception =
                            shouldThrow<ExpectedException> {
                                completeOauthAuthorizeFlowService.execute(reqDto)
                            }

                        exception.message shouldBe "이메일 또는 비밀번호가 일치하지 않습니다."
                        exception.statusCode shouldBe HttpStatus.UNAUTHORIZED

                        verify(exactly = 0) { mockAccountJpaRepository.findByEmail(any()) }
                        verify(exactly = 0) { mockIssueAuthorizationCodeService.execute(any(), any(), any(), any(), any(), any(), any()) }
                    }
                }

                context("승인 대기 중인(PENDING) 계정으로 로그인할 때") {
                    val reqDto =
                        OauthAuthorizeSubmitReqDto(
                            email = testEmail,
                            password = "password123!",
                            token = testToken,
                        )

                    val pendingAccount =
                        AccountJpaEntity().apply {
                            id = 2L
                            email = testEmail
                            password = "hashedPassword"
                            status = AccountStatus.PENDING
                        }

                    val mockStateEntity =
                        OauthAuthorizeStateRedisEntity(
                            token = testToken,
                            clientId = testClientId,
                            redirectUri = testRedirectUri,
                            state = "random-state",
                            codeChallenge = "challenge",
                            codeChallengeMethod = "S256",
                            scopes = setOf("self:read"),
                            ttl = 600,
                        )

                    beforeEach {
                        every { mockOauthAuthorizeStateRedisRepository.findById(testToken) } returns Optional.of(mockStateEntity)
                        every { mockAccountJpaRepository.findByEmail(testEmail) } returns Optional.of(pendingAccount)
                        every { mockPasswordEncoder.matches("password123!", pendingAccount.password) } returns true
                    }

                    it("FORBIDDEN ExpectedException 예외가 발생해야 한다") {
                        val exception =
                            shouldThrow<ExpectedException> {
                                completeOauthAuthorizeFlowService.execute(reqDto)
                            }

                        exception.message shouldBe "아직 승인되지 않은 계정입니다."
                        exception.statusCode shouldBe HttpStatus.FORBIDDEN

                        verify(exactly = 0) { mockIssueAuthorizationCodeService.execute(any(), any(), any(), any(), any(), any(), any()) }
                    }
                }

                context("미해소 정보 수정 요청이 있고 수정 필드 없이 로그인할 때") {
                    val reqDto =
                        OauthAuthorizeSubmitReqDto(
                            email = testEmail,
                            password = "password123!",
                            token = testToken,
                        )

                    val studentAccount =
                        AccountJpaEntity().apply {
                            id = 3L
                            email = testEmail
                            password = "hashedPassword"
                            objectId = 10L
                            objectType = AccountObjectType.STUDENT
                        }

                    val editRequest =
                        StudentDataEditRequestJpaEntity().apply {
                            studentId = 10L
                            requestStudentNumber = true
                        }

                    val mockStateEntity =
                        OauthAuthorizeStateRedisEntity(
                            token = testToken,
                            clientId = testClientId,
                            redirectUri = testRedirectUri,
                            state = "random-state",
                            codeChallenge = "challenge",
                            codeChallengeMethod = "S256",
                            scopes = setOf("self:read"),
                            ttl = 600,
                        )

                    beforeEach {
                        every { mockOauthAuthorizeStateRedisRepository.findById(testToken) } returns Optional.of(mockStateEntity)
                        every { mockAccountJpaRepository.findByEmail(testEmail) } returns Optional.of(studentAccount)
                        every { mockPasswordEncoder.matches("password123!", studentAccount.password) } returns true
                        every { mockStudentDataEditRequestJpaRepository.findByStudentId(10L) } returns Optional.of(editRequest)
                    }

                    it("UNPROCESSABLE_ENTITY ExpectedException 예외가 발생해야 한다") {
                        val exception =
                            shouldThrow<ExpectedException> {
                                completeOauthAuthorizeFlowService.execute(reqDto)
                            }

                        exception.message shouldBe "정보 수정이 필요합니다. 정보를 수정한 후 다시 로그인해주세요."
                        exception.statusCode shouldBe HttpStatus.UNPROCESSABLE_ENTITY

                        verify(exactly = 0) { mockIssueAuthorizationCodeService.execute(any(), any(), any(), any(), any(), any(), any()) }
                    }
                }

                context("미해소 정보 수정 요청이 있고 요청된 필드를 채워 로그인할 때") {
                    val reqDto =
                        OauthAuthorizeSubmitReqDto(
                            email = testEmail,
                            password = "password123!",
                            token = testToken,
                            studentGrade = 2,
                            studentClass = 1,
                            studentNumber = 5,
                        )

                    val studentAccount =
                        AccountJpaEntity().apply {
                            id = 3L
                            email = testEmail
                            password = "hashedPassword"
                            objectId = 10L
                            objectType = AccountObjectType.STUDENT
                        }

                    val editRequest =
                        StudentDataEditRequestJpaEntity().apply {
                            studentId = 10L
                            requestStudentNumber = true
                        }

                    val mockStudent =
                        StudentJpaEntity().apply {
                            id = 10L
                            name = "홍길동"
                            email = testEmail
                            sex = Sex.MAN
                        }

                    val mockStateEntity =
                        OauthAuthorizeStateRedisEntity(
                            token = testToken,
                            clientId = testClientId,
                            redirectUri = testRedirectUri,
                            state = "random-state",
                            codeChallenge = "challenge",
                            codeChallengeMethod = "S256",
                            scopes = setOf("self:read"),
                            ttl = 600,
                        )

                    beforeEach {
                        every { mockOauthAuthorizeStateRedisRepository.findById(testToken) } returns Optional.of(mockStateEntity)
                        every { mockAccountJpaRepository.findByEmail(testEmail) } returns Optional.of(studentAccount)
                        every { mockPasswordEncoder.matches("password123!", studentAccount.password) } returns true
                        every { mockStudentDataEditRequestJpaRepository.findByStudentId(10L) } returns Optional.of(editRequest)
                        every { mockStudentJpaRepository.findById(10L) } returns Optional.of(mockStudent)
                        every { mockStudentJpaRepository.existsByStudentNumberAndNotId(2, 1, 5, 10L) } returns false
                        every {
                            mockIssueAuthorizationCodeService.execute(any(), any(), any(), any(), any(), any(), any())
                        } returns "$testRedirectUri?code=test-code&state=random-state"
                        every { mockOauthConsentJpaRepository.findIdByAccountIdAndClientId(any(), any()) } returns 7L
                        every { mockIdpSessionRedisRepository.save(any<IdpSessionRedisEntity>()) } answers { firstArg() }
                        every {
                            mockIdpSessionHandoffRedisRepository.save(any<IdpSessionHandoffRedisEntity>())
                        } answers { firstArg() }
                    }

                    it("정보가 수정되고 302 리다이렉트 ResponseEntity가 반환되어야 한다") {
                        val response = completeOauthAuthorizeFlowService.execute(reqDto)

                        response.statusCode shouldBe HttpStatus.FOUND
                        mockStudent.studentNumber?.studentGrade shouldBe 2
                        mockStudent.studentNumber?.studentClass shouldBe 1
                        mockStudent.studentNumber?.studentNumber shouldBe 5

                        verify(exactly = 1) { mockStudentDataEditRequestJpaRepository.delete(editRequest) }
                    }
                }

                context("전공 동아리 수정 요청을 무소속(0)으로 해소하며 로그인할 때") {
                    val reqDto =
                        OauthAuthorizeSubmitReqDto(
                            email = testEmail,
                            password = "password123!",
                            token = testToken,
                            majorClubId = 0L,
                        )

                    val studentAccount =
                        AccountJpaEntity().apply {
                            id = 3L
                            email = testEmail
                            password = "hashedPassword"
                            objectId = 10L
                            objectType = AccountObjectType.STUDENT
                        }

                    val existingClub =
                        ClubJpaEntity().apply {
                            id = 1L
                            name = "SW개발동아리"
                        }

                    val editRequest =
                        StudentDataEditRequestJpaEntity().apply {
                            studentId = 10L
                            requestMajorClub = true
                        }

                    val mockStudent =
                        StudentJpaEntity().apply {
                            id = 10L
                            name = "홍길동"
                            email = testEmail
                            sex = Sex.MAN
                            majorClub = existingClub
                        }

                    val mockStateEntity =
                        OauthAuthorizeStateRedisEntity(
                            token = testToken,
                            clientId = testClientId,
                            redirectUri = testRedirectUri,
                            state = "random-state",
                            codeChallenge = "challenge",
                            codeChallengeMethod = "S256",
                            scopes = setOf("self:read"),
                            ttl = 600,
                        )

                    beforeEach {
                        every { mockOauthAuthorizeStateRedisRepository.findById(testToken) } returns Optional.of(mockStateEntity)
                        every { mockAccountJpaRepository.findByEmail(testEmail) } returns Optional.of(studentAccount)
                        every { mockPasswordEncoder.matches("password123!", studentAccount.password) } returns true
                        every { mockStudentDataEditRequestJpaRepository.findByStudentId(10L) } returns Optional.of(editRequest)
                        every { mockStudentJpaRepository.findById(10L) } returns Optional.of(mockStudent)
                        every {
                            mockIssueAuthorizationCodeService.execute(any(), any(), any(), any(), any(), any(), any())
                        } returns "$testRedirectUri?code=test-code&state=random-state"
                        every { mockIdpSessionRedisRepository.save(any()) } answers { firstArg() }
                        every { mockIdpSessionHandoffRedisRepository.save(any()) } answers { firstArg() }
                    }

                    it("동아리 조회 없이 전공 동아리가 무소속(null)으로 반영되어야 한다") {
                        val response = completeOauthAuthorizeFlowService.execute(reqDto)

                        response.statusCode shouldBe HttpStatus.FOUND
                        mockStudent.majorClub shouldBe null

                        verify(exactly = 0) { mockClubJpaRepository.findById(any()) }
                        verify(exactly = 1) { mockStudentDataEditRequestJpaRepository.delete(editRequest) }
                    }
                }

                context("전공 동아리 수정 요청을 실제 동아리 ID로 해소하며 로그인할 때") {
                    val reqDto =
                        OauthAuthorizeSubmitReqDto(
                            email = testEmail,
                            password = "password123!",
                            token = testToken,
                            majorClubId = 1L,
                        )

                    val studentAccount =
                        AccountJpaEntity().apply {
                            id = 3L
                            email = testEmail
                            password = "hashedPassword"
                            objectId = 10L
                            objectType = AccountObjectType.STUDENT
                        }

                    val newClub =
                        ClubJpaEntity().apply {
                            id = 1L
                            name = "SW개발동아리"
                        }

                    val editRequest =
                        StudentDataEditRequestJpaEntity().apply {
                            studentId = 10L
                            requestMajorClub = true
                        }

                    val mockStudent =
                        StudentJpaEntity().apply {
                            id = 10L
                            name = "홍길동"
                            email = testEmail
                            sex = Sex.MAN
                        }

                    val mockStateEntity =
                        OauthAuthorizeStateRedisEntity(
                            token = testToken,
                            clientId = testClientId,
                            redirectUri = testRedirectUri,
                            state = "random-state",
                            codeChallenge = "challenge",
                            codeChallengeMethod = "S256",
                            scopes = setOf("self:read"),
                            ttl = 600,
                        )

                    beforeEach {
                        every { mockOauthAuthorizeStateRedisRepository.findById(testToken) } returns Optional.of(mockStateEntity)
                        every { mockAccountJpaRepository.findByEmail(testEmail) } returns Optional.of(studentAccount)
                        every { mockPasswordEncoder.matches("password123!", studentAccount.password) } returns true
                        every { mockStudentDataEditRequestJpaRepository.findByStudentId(10L) } returns Optional.of(editRequest)
                        every { mockStudentJpaRepository.findById(10L) } returns Optional.of(mockStudent)
                        every { mockClubJpaRepository.findById(1L) } returns Optional.of(newClub)
                        every {
                            mockIssueAuthorizationCodeService.execute(any(), any(), any(), any(), any(), any(), any())
                        } returns "$testRedirectUri?code=test-code&state=random-state"
                        every { mockIdpSessionRedisRepository.save(any()) } answers { firstArg() }
                        every { mockIdpSessionHandoffRedisRepository.save(any()) } answers { firstArg() }
                    }

                    it("전공 동아리가 해당 동아리로 반영되어야 한다") {
                        val response = completeOauthAuthorizeFlowService.execute(reqDto)

                        response.statusCode shouldBe HttpStatus.FOUND
                        mockStudent.majorClub shouldBe newClub

                        verify(exactly = 1) { mockStudentDataEditRequestJpaRepository.delete(editRequest) }
                    }
                }

                context("추가 인증이 켜져 있을 때") {
                    val studentAccount =
                        AccountJpaEntity().apply {
                            id = 3L
                            email = testEmail
                            password = "hashedPassword"
                            objectId = 10L
                            objectType = AccountObjectType.STUDENT
                        }
                    val editRequest =
                        StudentDataEditRequestJpaEntity().apply {
                            studentId = 10L
                            requestStudentNumber = true
                        }
                    val reqDto =
                        OauthAuthorizeSubmitReqDto(
                            // 저장된 이메일과 대소문자가 달라도 같은 계정으로 다뤄야 한다.
                            email = "User@gsm.hs.kr",
                            password = "password123!",
                            token = testToken,
                            studentGrade = 2,
                            studentClass = 1,
                            studentNumber = 5,
                        )
                    val loginSlot = slot<MfaLoginRedisEntity>()

                    fun stubState(trustedDeviceHash: String?) {
                        every { mockOauthAuthorizeStateRedisRepository.findById(testToken) } returns
                            Optional.of(
                                OauthAuthorizeStateRedisEntity(
                                    token = testToken,
                                    clientId = testClientId,
                                    redirectUri = testRedirectUri,
                                    state = "random-state",
                                    codeChallenge = null,
                                    codeChallengeMethod = null,
                                    scopes = setOf("self:read"),
                                    trustedDeviceHash = trustedDeviceHash,
                                    ttl = 5,
                                ),
                            )
                    }

                    fun verifyNothingIssued() {
                        verify(exactly = 0) {
                            mockIssueAuthorizationCodeService.execute(any(), any(), any(), any(), any(), any(), any(), any())
                        }
                        verify(exactly = 0) { mockIdpSessionRedisRepository.save(any()) }
                        verify(exactly = 0) { mockIdpSessionHandoffRedisRepository.save(any()) }
                        verify(exactly = 0) { mockOauthConsentJpaRepository.upsertConsent(any(), any()) }
                        verify(exactly = 0) { mockStudentJpaRepository.findById(any()) }
                        verify(exactly = 0) { mockStudentDataEditRequestJpaRepository.delete(any()) }
                        verify(exactly = 0) { mockApplicationEventPublisher.publishEvent(any<Any>()) }
                    }

                    beforeEach {
                        every { mockMfaEnvironment.enabled } returns true
                        every { mockOauthEnvironment.frontendUrl } returns "https://oauth.datagsm.kr"
                        every { mockOauthEnvironment.authorizeStateExpirationMs } returns 600000L
                        every { mockAccountJpaRepository.findByEmail("User@gsm.hs.kr") } returns Optional.of(studentAccount)
                        every { mockPasswordEncoder.matches("password123!", studentAccount.password) } returns true
                        every { mockStudentDataEditRequestJpaRepository.findByStudentId(10L) } returns Optional.empty()
                        every { mockMfaLoginRedisRepository.save(capture(loginSlot)) } answers { firstArg() }
                        every { mockOauthAuthorizeStateRedisRepository.save(any()) } answers { firstArg() }
                        every { mockIdpSessionRedisRepository.save(any()) } answers { firstArg() }
                        every { mockIdpSessionHandoffRedisRepository.save(any()) } answers { firstArg() }
                        every { mockTrustedDeviceRedisRepository.findById("mine") } returns
                            Optional.of(TrustedDeviceRedisEntity("mine", testEmail))
                        every { mockTrustedDeviceRedisRepository.findById("others") } returns
                            Optional.of(TrustedDeviceRedisEntity("others", "other@gsm.hs.kr"))
                        every { mockTrustedDeviceRedisRepository.findById("expired") } returns Optional.empty()
                        every {
                            mockIssueAuthorizationCodeService.execute(any(), any(), any(), any(), any(), any(), any(), any())
                        } returns "$testRedirectUri?code=test-code"
                        every { mockOauthConsentJpaRepository.findIdByAccountIdAndClientId(any(), any()) } returns 7L
                    }

                    listOf("쿠키가 없는" to null, "만료된 신뢰 기기인" to "expired", "다른 계정이 신뢰한" to "others").forEach { (name, hash) ->
                        it("$name 기기이면 아무것도 발급하지 않고 추가 인증 화면으로 보내야 한다") {
                            // Given
                            stubState(hash)

                            // When
                            val response = completeOauthAuthorizeFlowService.execute(reqDto)

                            // Then
                            response.headers.location.toString() shouldBe
                                "https://oauth.datagsm.kr/oauth/mfa?token=${loginSlot.captured.token}"
                            loginSlot.captured.token shouldNotBe testToken
                            loginSlot.captured.stateToken shouldBe testToken
                            loginSlot.captured.email shouldBe testEmail
                            verifyNothingIssued()
                        }
                    }

                    it("추가 인증 도중 만료되지 않도록 인가 상태의 유효 시간을 다시 채워야 한다") {
                        stubState(null)

                        completeOauthAuthorizeFlowService.execute(reqDto)

                        verify(exactly = 1) {
                            mockOauthAuthorizeStateRedisRepository.save(match { it.token == testToken && it.ttl == 600L })
                        }
                        verify(exactly = 0) { mockOauthAuthorizeStateRedisRepository.deleteById(any()) }
                    }

                    it("다른 계정이 신뢰한 기기의 인가 상태를 연장할 때는 신뢰 표시를 지워야 한다") {
                        // Given
                        stubState("others")

                        // When
                        completeOauthAuthorizeFlowService.execute(reqDto)

                        // Then
                        verify(exactly = 1) {
                            mockOauthAuthorizeStateRedisRepository.save(match { it.token == testToken && it.trustedDeviceHash == null })
                        }
                    }

                    it("본인이 신뢰한 기기이면 추가 인증 없이 로그인을 마쳐야 한다") {
                        stubState("mine")

                        val response = completeOauthAuthorizeFlowService.execute(reqDto)

                        response.headers.location.toString() shouldStartWith "$testIssuerUrl/v1/oauth/authorize/session"
                        verify(exactly = 0) { mockMfaLoginRedisRepository.save(any()) }
                    }

                    it("학생 정보 입력값은 반영하지 않고 보관해야 한다") {
                        stubState(null)
                        every { mockStudentDataEditRequestJpaRepository.findByStudentId(10L) } returns Optional.of(editRequest)
                        every { mockStudentJpaRepository.existsByStudentNumberAndNotId(2, 1, 5, 10L) } returns false

                        completeOauthAuthorizeFlowService.execute(reqDto)

                        loginSlot.captured.studentData shouldBe
                            StudentDataEditInput(studentGrade = 2, studentClass = 1, studentNumber = 5)
                        verifyNothingIssued()
                    }

                    it("학생 정보 입력값이 잘못되었으면 추가 인증을 시작하지 않고 바로 알려야 한다") {
                        stubState(null)
                        every { mockStudentDataEditRequestJpaRepository.findByStudentId(10L) } returns Optional.of(editRequest)
                        every { mockStudentJpaRepository.existsByStudentNumberAndNotId(2, 1, 5, 10L) } returns true

                        shouldThrow<ExpectedException> { completeOauthAuthorizeFlowService.execute(reqDto) }.statusCode shouldBe
                            HttpStatus.CONFLICT
                        verify(exactly = 0) { mockMfaLoginRedisRepository.save(any()) }
                    }
                }
            }
        }
    })

private fun sha256Hex(value: String): String =
    MessageDigest
        .getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
