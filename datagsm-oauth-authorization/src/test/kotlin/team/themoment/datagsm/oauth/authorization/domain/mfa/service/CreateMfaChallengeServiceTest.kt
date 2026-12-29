package team.themoment.datagsm.oauth.authorization.domain.mfa.service

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.springframework.http.HttpStatus
import team.themoment.datagsm.common.domain.account.entity.AccountJpaEntity
import team.themoment.datagsm.common.domain.account.repository.AccountJpaRepository
import team.themoment.datagsm.common.domain.mfa.entity.MfaChallengeRedisEntity
import team.themoment.datagsm.common.domain.mfa.entity.constant.MfaChallengePurpose
import team.themoment.datagsm.common.domain.mfa.entity.constant.MfaMethod
import team.themoment.datagsm.common.domain.mfa.repository.PasskeyJpaRepository
import team.themoment.datagsm.common.global.dto.internal.RateLimitConsumeResult
import team.themoment.datagsm.oauth.authorization.domain.mfa.component.MfaAuthenticator
import team.themoment.datagsm.oauth.authorization.domain.mfa.component.MfaChallengeManager
import team.themoment.datagsm.oauth.authorization.domain.mfa.component.PasskeyAuthenticator
import team.themoment.datagsm.oauth.authorization.domain.mfa.service.impl.CreateMfaChallengeServiceImpl
import team.themoment.datagsm.oauth.authorization.global.security.annotation.PasswordResetRateLimitType
import team.themoment.datagsm.oauth.authorization.global.security.authentication.principal.OauthUserPrincipal
import team.themoment.datagsm.oauth.authorization.global.security.service.PasswordResetRateLimitService
import team.themoment.datagsm.oauth.authorization.global.service.EmailSenderService
import team.themoment.datagsm.oauth.authorization.global.template.EmailTemplate
import team.themoment.sdk.exception.ExpectedException
import java.util.Optional

class CreateMfaChallengeServiceTest :
    DescribeSpec({
        val email = "user@gsm.hs.kr"
        val principal = OauthUserPrincipal(email, "web", "hash-1")
        val account =
            AccountJpaEntity().apply {
                id = 1L
                this.email = email
            }

        lateinit var passkeyJpaRepository: PasskeyJpaRepository
        lateinit var passkeyAuthenticator: PasskeyAuthenticator
        lateinit var mfaChallengeManager: MfaChallengeManager
        lateinit var passwordResetRateLimitService: PasswordResetRateLimitService
        lateinit var emailSenderService: EmailSenderService
        lateinit var createMfaChallengeService: CreateMfaChallengeService

        beforeEach {
            passkeyJpaRepository = mockk()
            passkeyAuthenticator = mockk()
            mfaChallengeManager = mockk()
            passwordResetRateLimitService = mockk()
            emailSenderService = mockk(relaxed = true)
            val accountJpaRepository = mockk<AccountJpaRepository>()
            every { accountJpaRepository.findByEmail(email) } returns Optional.of(account)
            every { mfaChallengeManager.create(any(), any(), any(), any(), any()) } answers
                { MfaChallengeRedisEntity("challenge-1", firstArg(), secondArg(), thirdArg(), arg(3), arg(4), 300) }
            createMfaChallengeService =
                CreateMfaChallengeServiceImpl(
                    accountJpaRepository,
                    MfaAuthenticator(
                        passkeyJpaRepository,
                        passkeyAuthenticator,
                        mfaChallengeManager,
                        passwordResetRateLimitService,
                        emailSenderService,
                    ),
                )
        }

        describe("CreateMfaChallengeService 클래스의") {
            describe("execute 메서드는") {
                context("패스키가 등록된 계정일 때") {
                    it("패스키 옵션을 반환하고 메일을 보내지 않아야 한다") {
                        // Given
                        every { passkeyJpaRepository.existsByAccountId(1L) } returns true
                        every { passkeyAuthenticator.generateChallenge() } returns "secret"
                        every { passkeyAuthenticator.createAuthenticationOptions(account, "secret") } returns mapOf("challenge" to "secret")

                        // When
                        val result = createMfaChallengeService.execute(principal)

                        // Then
                        result.method shouldBe MfaMethod.PASSKEY
                        result.publicKey shouldBe mapOf("challenge" to "secret")
                        verify(exactly = 0) { emailSenderService.sendEmail(any(), any(), any()) }
                    }
                }

                context("패스키가 없는 계정일 때") {
                    beforeEach { every { passkeyJpaRepository.existsByAccountId(1L) } returns false }

                    it("저장한 코드를 메일로 보내고 응답에는 넣지 않아야 한다") {
                        // Given
                        every { passwordResetRateLimitService.tryConsume(email, PasswordResetRateLimitType.MFA_SEND) } returns
                            RateLimitConsumeResult(true, 2, 0)

                        // When
                        val result = createMfaChallengeService.execute(principal)

                        // Then
                        result.method shouldBe MfaMethod.EMAIL
                        result.publicKey shouldBe null
                        val codes = mutableListOf<String>()
                        verify(exactly = 1) {
                            mfaChallengeManager.create(MfaChallengePurpose.STEP_UP, MfaMethod.EMAIL, email, "hash-1", capture(codes))
                        }
                        verify(exactly = 1) { emailSenderService.sendEmail(email, EmailTemplate.MFA, codes.single()) }
                    }

                    it("발송 횟수를 넘기면 429 예외를 던지고 메일을 보내지 않아야 한다") {
                        // Given
                        every { passwordResetRateLimitService.tryConsume(email, PasswordResetRateLimitType.MFA_SEND) } returns
                            RateLimitConsumeResult(false, 0, 60)

                        // When & Then
                        shouldThrow<ExpectedException> { createMfaChallengeService.execute(principal) }.statusCode shouldBe
                            HttpStatus.TOO_MANY_REQUESTS
                        verify(exactly = 0) { emailSenderService.sendEmail(any(), any(), any()) }
                    }
                }
            }
        }
    })
