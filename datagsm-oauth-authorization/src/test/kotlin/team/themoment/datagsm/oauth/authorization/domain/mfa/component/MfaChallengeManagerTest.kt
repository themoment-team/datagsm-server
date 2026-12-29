package team.themoment.datagsm.oauth.authorization.domain.mfa.component

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.springframework.data.redis.core.RedisTemplate
import org.springframework.http.HttpStatus
import team.themoment.datagsm.common.domain.mfa.entity.MfaChallengeRedisEntity
import team.themoment.datagsm.common.domain.mfa.entity.constant.MfaChallengePurpose
import team.themoment.datagsm.common.domain.mfa.entity.constant.MfaMethod
import team.themoment.datagsm.common.domain.mfa.repository.MfaChallengeRedisRepository
import team.themoment.sdk.exception.ExpectedException
import java.util.Optional

class MfaChallengeManagerTest :
    DescribeSpec({
        val challenge =
            MfaChallengeRedisEntity(
                id = "challenge-1",
                purpose = MfaChallengePurpose.STEP_UP,
                method = MfaMethod.EMAIL,
                email = "user@gsm.hs.kr",
                boundTokenHash = "hash-1",
                secret = "12345678",
                ttl = 300,
            )

        lateinit var mfaChallengeRedisRepository: MfaChallengeRedisRepository
        lateinit var redisTemplate: RedisTemplate<String, String>
        lateinit var mfaChallengeManager: MfaChallengeManager

        beforeEach {
            mfaChallengeRedisRepository = mockk()
            redisTemplate = mockk()
            every { mfaChallengeRedisRepository.findById("challenge-1") } returns Optional.of(challenge)
            every { mfaChallengeRedisRepository.findById("missing") } returns Optional.empty()
            mfaChallengeManager = MfaChallengeManager(mfaChallengeRedisRepository, redisTemplate)
        }

        describe("MfaChallengeManager 클래스의") {
            describe("get 메서드는") {
                context("용도, 이메일, 토큰이 모두 일치할 때") {
                    it("챌린지를 반환해야 한다") {
                        mfaChallengeManager.get("challenge-1", MfaChallengePurpose.STEP_UP, "user@gsm.hs.kr", "hash-1") shouldBe challenge
                    }
                }

                context("하나라도 다르거나 만료되었을 때") {
                    it("404 예외를 던져야 한다") {
                        listOf(
                            { mfaChallengeManager.get("missing", MfaChallengePurpose.STEP_UP, "user@gsm.hs.kr", "hash-1") },
                            {
                                mfaChallengeManager.get(
                                    "challenge-1",
                                    MfaChallengePurpose.PASSKEY_REGISTRATION,
                                    "user@gsm.hs.kr",
                                    "hash-1",
                                )
                            },
                            { mfaChallengeManager.get("challenge-1", MfaChallengePurpose.STEP_UP, "other@gsm.hs.kr", "hash-1") },
                            { mfaChallengeManager.get("challenge-1", MfaChallengePurpose.STEP_UP, "user@gsm.hs.kr", "hash-2") },
                        ).forEach { call ->
                            shouldThrow<ExpectedException> { call() }.statusCode shouldBe HttpStatus.NOT_FOUND
                        }
                    }
                }
            }

            describe("consume 메서드는") {
                context("다른 요청이 먼저 사용했을 때") {
                    it("404 예외를 던져야 한다") {
                        // Given
                        every { redisTemplate.delete("mfa_challenge:challenge-1") } returnsMany listOf(true, false)
                        every { redisTemplate.opsForSet().remove("mfa_challenge", "challenge-1") } returns 1L

                        // When
                        mfaChallengeManager.consume(challenge)

                        // Then
                        shouldThrow<ExpectedException> { mfaChallengeManager.consume(challenge) }.statusCode shouldBe HttpStatus.NOT_FOUND
                        verify(exactly = 1) { redisTemplate.opsForSet().remove("mfa_challenge", "challenge-1") }
                    }
                }
            }
        }
    })
