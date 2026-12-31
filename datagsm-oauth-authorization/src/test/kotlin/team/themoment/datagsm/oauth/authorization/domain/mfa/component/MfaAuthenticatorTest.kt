package team.themoment.datagsm.oauth.authorization.domain.mfa.component

import io.kotest.core.spec.style.DescribeSpec
import io.mockk.every
import io.mockk.justRun
import io.mockk.mockk
import io.mockk.verify
import team.themoment.datagsm.common.domain.account.entity.AccountJpaEntity
import team.themoment.datagsm.common.domain.mfa.entity.MfaChallengeRedisEntity
import team.themoment.datagsm.common.domain.mfa.entity.constant.MfaChallengePurpose
import team.themoment.datagsm.common.domain.mfa.entity.constant.MfaMethod
import team.themoment.datagsm.common.domain.mfa.repository.PasskeyJpaRepository
import team.themoment.datagsm.common.global.dto.internal.RateLimitConsumeResult
import team.themoment.datagsm.oauth.authorization.global.security.annotation.PasswordResetRateLimitType
import team.themoment.datagsm.oauth.authorization.global.security.service.PasswordResetRateLimitService
import team.themoment.datagsm.oauth.authorization.global.template.EmailTemplate

class MfaAuthenticatorTest :
    DescribeSpec({
        val email = "user@gsm.hs.kr"
        val account =
            AccountJpaEntity().apply {
                id = 1L
                this.email = email
            }

        lateinit var mfaChallengeManager: MfaChallengeManager
        lateinit var passwordResetRateLimitService: PasswordResetRateLimitService
        lateinit var mfaAuthenticator: MfaAuthenticator

        beforeEach {
            val passkeyJpaRepository = mockk<PasskeyJpaRepository>()
            every { passkeyJpaRepository.existsByAccountId(1L) } returns false
            mfaChallengeManager = mockk()
            passwordResetRateLimitService = mockk(relaxUnitFun = true)
            every { passwordResetRateLimitService.tryConsume(any(), any()) } returns RateLimitConsumeResult(true, 1, 0)
            mfaAuthenticator =
                MfaAuthenticator(passkeyJpaRepository, mockk(), mfaChallengeManager, passwordResetRateLimitService, mockk(relaxed = true))
        }

        fun challenge(purpose: MfaChallengePurpose) =
            MfaChallengeRedisEntity("challenge-1", purpose, MfaMethod.EMAIL, email, "hash-1", "12345678", 300)

        describe("MfaAuthenticator 클래스의") {
            describe("request 메서드는") {
                listOf(
                    MfaChallengePurpose.STEP_UP to PasswordResetRateLimitType.MFA_SEND,
                    MfaChallengePurpose.LOGIN to PasswordResetRateLimitType.MFA_LOGIN_SEND,
                ).forEach { (purpose, limit) ->
                    it("$purpose 용도의 발송 횟수를 $limit 한도에서만 차감해야 한다") {
                        // Given
                        every { mfaChallengeManager.create(purpose, MfaMethod.EMAIL, email, "hash-1", any()) } returns challenge(purpose)

                        // When
                        mfaAuthenticator.request(account, purpose, "hash-1", EmailTemplate.MFA)

                        // Then
                        verify(exactly = 1) { passwordResetRateLimitService.tryConsume(email, limit) }
                        verify(exactly = 1) { passwordResetRateLimitService.tryConsume(any(), any()) }
                    }
                }
            }

            describe("verify 메서드는") {
                listOf(
                    MfaChallengePurpose.STEP_UP to PasswordResetRateLimitType.MFA_VERIFY,
                    MfaChallengePurpose.LOGIN to PasswordResetRateLimitType.MFA_LOGIN_VERIFY,
                    MfaChallengePurpose.PASSWORD_RESET to PasswordResetRateLimitType.MFA_PASSWORD_RESET_VERIFY,
                ).forEach { (purpose, limit) ->
                    it("$purpose 용도의 시도 횟수를 $limit 한도에서만 차감하고 되돌려야 한다") {
                        // Given
                        every { mfaChallengeManager.get("challenge-1", purpose, email, "hash-1") } returns challenge(purpose)
                        justRun { mfaChallengeManager.consume(any()) }

                        // When
                        mfaAuthenticator.verify(account, purpose, "hash-1", "challenge-1", "12345678", null)

                        // Then
                        verify(exactly = 1) { passwordResetRateLimitService.tryConsume(email, limit) }
                        verify(exactly = 1) { passwordResetRateLimitService.tryConsume(any(), any()) }
                        verify(exactly = 1) { passwordResetRateLimitService.refund(email, limit) }
                    }
                }
            }
        }
    })
