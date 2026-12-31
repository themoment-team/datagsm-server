package team.themoment.datagsm.oauth.authorization.domain.account.password.service.impl

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.justRun
import io.mockk.mockk
import io.mockk.verify
import org.springframework.http.HttpStatus
import org.springframework.security.crypto.password.PasswordEncoder
import team.themoment.datagsm.common.domain.account.dto.request.ChangePasswordReqDto
import team.themoment.datagsm.common.domain.account.entity.AccountJpaEntity
import team.themoment.datagsm.common.domain.account.entity.PasswordResetCodeRedisEntity
import team.themoment.datagsm.common.domain.account.repository.AccountJpaRepository
import team.themoment.datagsm.common.domain.account.repository.PasswordResetCodeRedisRepository
import team.themoment.datagsm.common.domain.mfa.entity.constant.MfaChallengePurpose
import team.themoment.datagsm.common.domain.mfa.repository.PasskeyJpaRepository
import team.themoment.datagsm.common.domain.oauth.repository.IdpSessionRedisRepository
import team.themoment.datagsm.common.global.security.util.OpaqueTokenHashUtil
import team.themoment.datagsm.oauth.authorization.domain.account.service.impl.ModifyPasswordServiceImpl
import team.themoment.datagsm.oauth.authorization.domain.mfa.component.MfaAuthenticator
import team.themoment.datagsm.oauth.authorization.global.data.MfaEnvironment
import team.themoment.datagsm.oauth.authorization.global.security.annotation.PasswordResetRateLimitType
import team.themoment.datagsm.oauth.authorization.global.security.service.PasswordResetRateLimitService
import team.themoment.sdk.exception.ExpectedException
import java.util.Optional

class ModifyPasswordPasskeyTest :
    DescribeSpec({
        val email = "user@gsm.hs.kr"
        val code = "12345678"
        val credential = mapOf<String, Any?>("id" to "credential-1")

        lateinit var account: AccountJpaEntity
        lateinit var passwordEncoder: PasswordEncoder
        lateinit var idpSessionRedisRepository: IdpSessionRedisRepository
        lateinit var passkeyJpaRepository: PasskeyJpaRepository
        lateinit var mfaAuthenticator: MfaAuthenticator
        lateinit var passwordResetRateLimitService: PasswordResetRateLimitService

        beforeEach {
            account =
                AccountJpaEntity().apply {
                    id = 1L
                    this.email = email
                    password = "old-hash"
                }
            passwordEncoder = mockk()
            idpSessionRedisRepository = mockk(relaxed = true)
            passkeyJpaRepository = mockk()
            mfaAuthenticator = mockk()
            passwordResetRateLimitService = mockk(relaxUnitFun = true)
            every { passwordEncoder.matches("new-password", "old-hash") } returns false
            every { passwordEncoder.matches("old-password", "old-hash") } returns true
            every { passwordEncoder.encode("new-password") } returns "new-hash"
            every { passkeyJpaRepository.existsByAccountId(1L) } returns true
        }

        fun execute(
            newPassword: String = "new-password",
            challengeId: String? = null,
            enabled: Boolean = true,
        ) {
            val passwordResetCodeRedisRepository = mockk<PasswordResetCodeRedisRepository>(relaxed = true)
            val accountJpaRepository = mockk<AccountJpaRepository>()
            every { passwordResetCodeRedisRepository.findById(email) } returns
                Optional.of(PasswordResetCodeRedisEntity(email, code, verified = true, ttl = 300))
            every { accountJpaRepository.findByEmail(email) } returns Optional.of(account)
            every { accountJpaRepository.save(account) } returns account
            ModifyPasswordServiceImpl(
                passwordResetCodeRedisRepository,
                accountJpaRepository,
                passwordEncoder,
                mockk(relaxed = true),
                idpSessionRedisRepository,
                mockk(relaxed = true),
                mockk(relaxed = true),
                passkeyJpaRepository,
                mfaAuthenticator,
                passwordResetRateLimitService,
                MfaEnvironment(enabled, "datagsm.kr", emptySet(), emptySet()),
            ).execute(ChangePasswordReqDto(email, code, newPassword, challengeId, credential.takeIf { challengeId != null }))
        }

        fun verifyPassword(expected: String) {
            account.password shouldBe expected
            verify(exactly = if (expected == "old-hash") 0 else 1) { idpSessionRedisRepository.deleteAll(any()) }
        }

        describe("ModifyPasswordService 클래스의") {
            describe("execute 메서드는") {
                context("패스키가 등록된 계정이 패스키 인증 없이 요청했을 때") {
                    it("428 예외를 던지고 시도 횟수를 되돌려야 한다") {
                        // When
                        val exception = shouldThrow<ExpectedException> { execute() }

                        // Then
                        exception.statusCode shouldBe HttpStatus.PRECONDITION_REQUIRED
                        verifyPassword("old-hash")
                        verify(exactly = 1) { passwordResetRateLimitService.refund(email, PasswordResetRateLimitType.MODIFY_PASSWORD) }
                    }

                    it("한도 없이 현재 비밀번호를 맞혀 볼 수 없도록 새 비밀번호를 비교하지 않아야 한다") {
                        shouldThrow<ExpectedException> { execute(newPassword = "old-password") }.statusCode shouldBe
                            HttpStatus.PRECONDITION_REQUIRED
                        verify(exactly = 0) { passwordEncoder.matches(any(), any()) }
                    }
                }

                context("패스키 인증 결과를 함께 보냈을 때") {
                    it("재설정 용도로 이 코드에 묶인 인증을 확인한 뒤 비밀번호를 변경해야 한다") {
                        // Given
                        justRun {
                            mfaAuthenticator.verify(
                                account,
                                MfaChallengePurpose.PASSWORD_RESET,
                                OpaqueTokenHashUtil.hash(code),
                                "challenge-1",
                                null,
                                credential,
                            )
                        }

                        // When
                        execute(challengeId = "challenge-1")

                        // Then
                        verifyPassword("new-hash")
                        verify(exactly = 0) { passwordResetRateLimitService.refund(any(), any()) }
                    }

                    it("인증에 실패하면 비밀번호와 세션을 그대로 두어야 한다") {
                        // Given
                        every { mfaAuthenticator.verify(any(), any(), any(), any(), any(), any()) } throws
                            ExpectedException("실패", HttpStatus.BAD_REQUEST)

                        // When & Then
                        shouldThrow<ExpectedException> { execute(challengeId = "challenge-1") }
                        verifyPassword("old-hash")
                    }

                    it("이전 비밀번호와 같으면 인증을 소비하지 않고 시도 횟수도 되돌리지 않아야 한다") {
                        shouldThrow<ExpectedException> { execute("old-password", "challenge-1") }.statusCode shouldBe
                            HttpStatus.BAD_REQUEST
                        verify(exactly = 0) { mfaAuthenticator.verify(any(), any(), any(), any(), any(), any()) }
                        verify(exactly = 0) { passwordResetRateLimitService.refund(any(), any()) }
                    }
                }

                context("패스키를 요구하지 않는 상황일 때") {
                    it("패스키가 없는 계정이면 재설정 코드만으로 변경해야 한다") {
                        every { passkeyJpaRepository.existsByAccountId(1L) } returns false
                        execute()
                        verifyPassword("new-hash")
                    }

                    it("추가 인증이 꺼져 있으면 패스키가 있어도 재설정 코드만으로 변경해야 한다") {
                        execute(enabled = false)
                        verifyPassword("new-hash")
                    }
                }
            }
        }
    })
