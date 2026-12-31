package team.themoment.datagsm.oauth.authorization.domain.mfa.service

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.justRun
import io.mockk.mockk
import io.mockk.verify
import org.springframework.http.HttpStatus
import team.themoment.datagsm.common.domain.account.entity.AccountJpaEntity
import team.themoment.datagsm.common.domain.account.repository.AccountJpaRepository
import team.themoment.datagsm.common.domain.mfa.dto.request.VerifyMfaChallengeReqDto
import team.themoment.datagsm.common.domain.mfa.entity.MfaChallengeRedisEntity
import team.themoment.datagsm.common.domain.mfa.entity.constant.MfaChallengePurpose
import team.themoment.datagsm.common.domain.mfa.entity.constant.MfaMethod
import team.themoment.datagsm.common.domain.mfa.repository.MfaProofRedisRepository
import team.themoment.datagsm.common.domain.mfa.repository.PasskeyJpaRepository
import team.themoment.datagsm.common.global.dto.internal.RateLimitConsumeResult
import team.themoment.datagsm.oauth.authorization.domain.mfa.component.MfaAuthenticator
import team.themoment.datagsm.oauth.authorization.domain.mfa.component.MfaChallengeManager
import team.themoment.datagsm.oauth.authorization.domain.mfa.component.PasskeyAuthenticator
import team.themoment.datagsm.oauth.authorization.domain.mfa.service.impl.VerifyMfaChallengeServiceImpl
import team.themoment.datagsm.oauth.authorization.global.security.annotation.PasswordResetRateLimitType
import team.themoment.datagsm.oauth.authorization.global.security.authentication.principal.OauthUserPrincipal
import team.themoment.datagsm.oauth.authorization.global.security.service.PasswordResetRateLimitService
import team.themoment.sdk.exception.ExpectedException
import java.util.Optional

class VerifyMfaChallengeServiceTest :
    DescribeSpec({
        val email = "user@gsm.hs.kr"
        val principal = OauthUserPrincipal(email, "web", "hash-1")
        val account =
            AccountJpaEntity().apply {
                id = 1L
                this.email = email
            }
        val credential = mapOf<String, Any?>("id" to "credential")

        lateinit var passkeyJpaRepository: PasskeyJpaRepository
        lateinit var passkeyAuthenticator: PasskeyAuthenticator
        lateinit var mfaChallengeManager: MfaChallengeManager
        lateinit var mfaProofRedisRepository: MfaProofRedisRepository
        lateinit var passwordResetRateLimitService: PasswordResetRateLimitService
        lateinit var verifyMfaChallengeService: VerifyMfaChallengeService

        fun stubChallenge(method: MfaMethod) {
            val challenge = MfaChallengeRedisEntity("challenge-1", MfaChallengePurpose.STEP_UP, method, email, "hash-1", "12345678", 300)
            every { mfaChallengeManager.get("challenge-1", MfaChallengePurpose.STEP_UP, email, "hash-1") } returns challenge
            justRun { mfaChallengeManager.consume(challenge) }
        }

        beforeEach {
            passkeyJpaRepository = mockk()
            every { passkeyJpaRepository.existsByAccountId(1L) } returns false
            passkeyAuthenticator = mockk()
            mfaChallengeManager = mockk()
            mfaProofRedisRepository = mockk(relaxed = true)
            passwordResetRateLimitService = mockk(relaxed = true)
            every { passwordResetRateLimitService.tryConsume(email, PasswordResetRateLimitType.MFA_VERIFY) } returns
                RateLimitConsumeResult(true, 4, 0)
            val accountJpaRepository = mockk<AccountJpaRepository>()
            every { accountJpaRepository.findByEmail(email) } returns Optional.of(account)
            verifyMfaChallengeService =
                VerifyMfaChallengeServiceImpl(
                    accountJpaRepository,
                    MfaAuthenticator(
                        passkeyJpaRepository,
                        passkeyAuthenticator,
                        mfaChallengeManager,
                        passwordResetRateLimitService,
                        mockk(),
                    ),
                    mfaProofRedisRepository,
                )
        }

        describe("VerifyMfaChallengeService 클래스의") {
            describe("execute 메서드는") {
                context("이메일 코드가 일치할 때") {
                    it("현재 토큰에 증표를 저장하고 시도 횟수를 되돌려야 한다") {
                        // Given
                        stubChallenge(MfaMethod.EMAIL)

                        // When
                        verifyMfaChallengeService.execute(principal, VerifyMfaChallengeReqDto("challenge-1", code = "12345678"))

                        // Then
                        verify(exactly = 1) { mfaProofRedisRepository.save("hash-1", email) }
                        verify(exactly = 1) { passwordResetRateLimitService.refund(email, PasswordResetRateLimitType.MFA_VERIFY) }
                    }
                }

                context("패스키 서명이 유효할 때") {
                    it("현재 토큰에 증표를 저장해야 한다") {
                        // Given
                        stubChallenge(MfaMethod.PASSKEY)
                        justRun { passkeyAuthenticator.authenticate(account, "12345678", credential) }

                        // When
                        verifyMfaChallengeService.execute(principal, VerifyMfaChallengeReqDto("challenge-1", credential = credential))

                        // Then
                        verify(exactly = 1) { mfaProofRedisRepository.save("hash-1", email) }
                    }
                }

                listOf(
                    Triple("이메일 코드가 다를 때", MfaMethod.EMAIL, VerifyMfaChallengeReqDto("challenge-1", code = "00000000")),
                    Triple("이메일 요청에 코드를 보내지 않았을 때", MfaMethod.EMAIL, VerifyMfaChallengeReqDto("challenge-1", credential = credential)),
                    Triple("패스키 계정이 코드로 인증하려 할 때", MfaMethod.PASSKEY, VerifyMfaChallengeReqDto("challenge-1", code = "12345678")),
                ).forEach { (situation, method, reqDto) ->
                    context(situation) {
                        it("400 예외를 던지고 증표를 저장하거나 시도 횟수를 되돌리지 않아야 한다") {
                            // Given
                            stubChallenge(method)

                            // When & Then
                            shouldThrow<ExpectedException> { verifyMfaChallengeService.execute(principal, reqDto) }.statusCode shouldBe
                                HttpStatus.BAD_REQUEST
                            verify(exactly = 0) { mfaProofRedisRepository.save(any(), any()) }
                            verify(exactly = 0) { passwordResetRateLimitService.refund(any(), any()) }
                        }
                    }
                }

                context("이메일 코드를 받은 뒤 패스키를 등록했을 때") {
                    it("코드가 맞아도 404 예외를 던지고 증표를 저장하지 않아야 한다") {
                        // Given
                        stubChallenge(MfaMethod.EMAIL)
                        every { passkeyJpaRepository.existsByAccountId(1L) } returns true

                        // When & Then
                        shouldThrow<ExpectedException> {
                            verifyMfaChallengeService.execute(principal, VerifyMfaChallengeReqDto("challenge-1", code = "12345678"))
                        }.statusCode shouldBe HttpStatus.NOT_FOUND
                        verify(exactly = 0) { mfaProofRedisRepository.save(any(), any()) }
                    }
                }

                context("시도 횟수를 모두 썼을 때") {
                    it("코드가 맞아도 확인하지 않고 429 예외를 던져야 한다") {
                        // Given
                        stubChallenge(MfaMethod.EMAIL)
                        every { passwordResetRateLimitService.tryConsume(email, PasswordResetRateLimitType.MFA_VERIFY) } returns
                            RateLimitConsumeResult(false, 0, 60)

                        // When & Then
                        shouldThrow<ExpectedException> {
                            verifyMfaChallengeService.execute(principal, VerifyMfaChallengeReqDto("challenge-1", code = "12345678"))
                        }.statusCode shouldBe HttpStatus.TOO_MANY_REQUESTS
                        verify(exactly = 0) { mfaChallengeManager.get(any(), any(), any(), any()) }
                        verify(exactly = 0) { mfaProofRedisRepository.save(any(), any()) }
                    }
                }

                context("다른 요청이 같은 챌린지를 먼저 사용했을 때") {
                    it("증표를 저장하지 않아야 한다") {
                        // Given
                        stubChallenge(MfaMethod.EMAIL)
                        every { mfaChallengeManager.consume(any()) } throws ExpectedException("사용됨", HttpStatus.NOT_FOUND)

                        // When & Then
                        shouldThrow<ExpectedException> {
                            verifyMfaChallengeService.execute(principal, VerifyMfaChallengeReqDto("challenge-1", code = "12345678"))
                        }
                        verify(exactly = 0) { mfaProofRedisRepository.save(any(), any()) }
                    }
                }
            }
        }
    })
