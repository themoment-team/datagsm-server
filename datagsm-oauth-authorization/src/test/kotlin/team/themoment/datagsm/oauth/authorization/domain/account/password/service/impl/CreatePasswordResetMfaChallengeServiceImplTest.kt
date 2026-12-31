package team.themoment.datagsm.oauth.authorization.domain.account.password.service.impl

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.springframework.data.redis.core.RedisTemplate
import org.springframework.http.HttpStatus
import team.themoment.datagsm.common.domain.account.dto.request.VerifyPasswordResetCodeReqDto
import team.themoment.datagsm.common.domain.account.entity.AccountJpaEntity
import team.themoment.datagsm.common.domain.account.entity.PasswordResetCodeRedisEntity
import team.themoment.datagsm.common.domain.account.repository.AccountJpaRepository
import team.themoment.datagsm.common.domain.account.repository.PasswordResetCodeRedisRepository
import team.themoment.datagsm.common.domain.mfa.dto.response.MfaChallengeResDto
import team.themoment.datagsm.common.domain.mfa.entity.constant.MfaChallengePurpose
import team.themoment.datagsm.common.domain.mfa.entity.constant.MfaMethod
import team.themoment.datagsm.common.global.security.util.OpaqueTokenHashUtil
import team.themoment.datagsm.oauth.authorization.domain.account.service.impl.CreatePasswordResetMfaChallengeServiceImpl
import team.themoment.datagsm.oauth.authorization.domain.mfa.component.MfaAuthenticator
import team.themoment.sdk.exception.ExpectedException
import java.time.Duration
import java.util.Optional

class CreatePasswordResetMfaChallengeServiceImplTest :
    DescribeSpec({
        val email = "user@gsm.hs.kr"
        val code = "12345678"
        val account = AccountJpaEntity().apply { this.email = email }

        lateinit var passwordResetCodeRedisRepository: PasswordResetCodeRedisRepository
        lateinit var mfaAuthenticator: MfaAuthenticator
        lateinit var redisTemplate: RedisTemplate<String, String>

        beforeEach {
            passwordResetCodeRedisRepository = mockk()
            mfaAuthenticator = mockk()
            redisTemplate = mockk()
            every { redisTemplate.expire(any(), any<Duration>()) } returns true
        }

        fun execute(
            resetCode: PasswordResetCodeRedisEntity?,
            requestCode: String = code,
        ): MfaChallengeResDto {
            val accountJpaRepository = mockk<AccountJpaRepository>()
            every { passwordResetCodeRedisRepository.findById(email) } returns Optional.ofNullable(resetCode)
            every { accountJpaRepository.findByEmail(email) } returns Optional.of(account)
            return CreatePasswordResetMfaChallengeServiceImpl(
                passwordResetCodeRedisRepository,
                accountJpaRepository,
                mfaAuthenticator,
                redisTemplate,
            ).execute(VerifyPasswordResetCodeReqDto(email, requestCode))
        }

        describe("CreatePasswordResetMfaChallengeService 클래스의") {
            describe("execute 메서드는") {
                val verifiedCode = PasswordResetCodeRedisEntity(email, code, verified = true, ttl = 10)

                it("재설정 용도로 이 코드에 묶인 챌린지를 발급하고 코드를 다시 저장하지 않고 유효 시간만 늘려야 한다") {
                    // Given
                    val challenge = MfaChallengeResDto("challenge-1", MfaMethod.PASSKEY, emptyMap())
                    every {
                        mfaAuthenticator.requestPasskey(account, MfaChallengePurpose.PASSWORD_RESET, OpaqueTokenHashUtil.hash(code))
                    } returns challenge

                    // When
                    val result = execute(verifiedCode)

                    // Then
                    result shouldBe challenge
                    verify(exactly = 1) { redisTemplate.expire("passwordResetCode:$email", Duration.ofMinutes(5)) }
                    verify(exactly = 0) { passwordResetCodeRedisRepository.save(any()) }
                }

                it("등록된 패스키가 없으면 409 예외를 던져야 한다") {
                    every { mfaAuthenticator.requestPasskey(any(), any(), any()) } returns null
                    shouldThrow<ExpectedException> { execute(verifiedCode) }.statusCode shouldBe HttpStatus.CONFLICT
                    verify(exactly = 0) { redisTemplate.expire(any(), any<Duration>()) }
                }

                it("검증을 마치지 않은 코드이면 패스키 등록 여부를 알려 주지 않아야 한다") {
                    listOf(
                        Triple(null, code, HttpStatus.NOT_FOUND),
                        Triple(verifiedCode, "87654321", HttpStatus.BAD_REQUEST),
                        Triple(verifiedCode.copy(verified = false), code, HttpStatus.BAD_REQUEST),
                    ).forEach { (resetCode, requestCode, status) ->
                        shouldThrow<ExpectedException> { execute(resetCode, requestCode) }.statusCode shouldBe status
                    }
                    verify(exactly = 0) { mfaAuthenticator.requestPasskey(any(), any(), any()) }
                }
            }
        }
    })
