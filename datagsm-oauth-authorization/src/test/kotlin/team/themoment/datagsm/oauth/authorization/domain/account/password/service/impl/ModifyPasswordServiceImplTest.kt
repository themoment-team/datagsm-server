package team.themoment.datagsm.oauth.authorization.domain.account.password.service.impl

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.springframework.security.crypto.password.PasswordEncoder
import team.themoment.datagsm.common.domain.account.dto.request.ChangePasswordReqDto
import team.themoment.datagsm.common.domain.account.entity.AccountJpaEntity
import team.themoment.datagsm.common.domain.account.entity.PasswordResetCodeRedisEntity
import team.themoment.datagsm.common.domain.account.repository.AccountJpaRepository
import team.themoment.datagsm.common.domain.account.repository.PasswordResetCodeRedisRepository
import team.themoment.datagsm.common.domain.mfa.entity.MfaLoginRedisEntity
import team.themoment.datagsm.common.domain.mfa.entity.TrustedDeviceRedisEntity
import team.themoment.datagsm.common.domain.mfa.repository.MfaLoginRedisRepository
import team.themoment.datagsm.common.domain.mfa.repository.TrustedDeviceRedisRepository
import team.themoment.datagsm.common.domain.oauth.entity.IdpSessionRedisEntity
import team.themoment.datagsm.common.domain.oauth.entity.OauthRefreshTokenRedisEntity
import team.themoment.datagsm.common.domain.oauth.repository.IdpSessionRedisRepository
import team.themoment.datagsm.common.domain.oauth.repository.OauthRefreshTokenRedisRepository
import team.themoment.datagsm.oauth.authorization.domain.account.service.impl.ModifyPasswordServiceImpl
import team.themoment.datagsm.oauth.authorization.global.data.MfaEnvironment
import team.themoment.sdk.exception.ExpectedException
import java.util.Optional

class ModifyPasswordServiceImplTest :
    BehaviorSpec({
        val passwordResetCodeRedisRepository = mockk<PasswordResetCodeRedisRepository>(relaxed = true)
        val accountJpaRepository = mockk<AccountJpaRepository>()
        val passwordEncoder = mockk<PasswordEncoder>()
        val oauthRefreshTokenRedisRepository = mockk<OauthRefreshTokenRedisRepository>(relaxed = true)
        val idpSessionRedisRepository = mockk<IdpSessionRedisRepository>(relaxed = true)

        val trustedDeviceRedisRepository = mockk<TrustedDeviceRedisRepository>(relaxed = true)
        val mfaLoginRedisRepository = mockk<MfaLoginRedisRepository>(relaxed = true)

        val service =
            ModifyPasswordServiceImpl(
                passwordResetCodeRedisRepository,
                accountJpaRepository,
                passwordEncoder,
                oauthRefreshTokenRedisRepository,
                idpSessionRedisRepository,
                trustedDeviceRedisRepository,
                mfaLoginRedisRepository,
                mockk(),
                mockk(),
                mockk(),
                MfaEnvironment(enabled = false, rpId = "datagsm.kr", allowedOrigins = emptySet(), allowedClientIds = emptySet()),
            )

        Given("verified가 false일 때") {
            val email = "user@gsm.hs.kr"
            val code = "12345678"
            val newPassword = "newPassword123!"
            val reqDto = ChangePasswordReqDto(email = email, code = code, newPassword = newPassword)
            val redisEntity =
                PasswordResetCodeRedisEntity(
                    email = email,
                    code = code,
                    verified = false,
                    ttl = 300,
                )

            every { passwordResetCodeRedisRepository.findById(email) } returns Optional.of(redisEntity)

            When("비밀번호 변경을 요청하면") {
                Then("400 Bad Request 예외가 발생한다") {
                    val exception =
                        shouldThrow<ExpectedException> {
                            service.execute(reqDto)
                        }

                    exception.message shouldBe "인증 코드 검증이 필요합니다."
                }
            }
        }

        Given("코드가 일치하지 않을 때") {
            val email = "user@gsm.hs.kr"
            val correctCode = "12345678"
            val wrongCode = "87654321"
            val newPassword = "newPassword123!"
            val reqDto = ChangePasswordReqDto(email = email, code = wrongCode, newPassword = newPassword)
            val redisEntity =
                PasswordResetCodeRedisEntity(
                    email = email,
                    code = correctCode,
                    verified = true,
                    ttl = 300,
                )

            every { passwordResetCodeRedisRepository.findById(email) } returns Optional.of(redisEntity)

            When("비밀번호 변경을 요청하면") {
                Then("400 Bad Request 예외가 발생한다") {
                    val exception =
                        shouldThrow<ExpectedException> {
                            service.execute(reqDto)
                        }

                    exception.message shouldBe "인증 코드가 일치하지 않습니다."
                }
            }
        }

        Given("존재하지 않는 계정으로") {
            val email = "nonexistent@gsm.hs.kr"
            val code = "12345678"
            val newPassword = "newPassword123!"
            val reqDto = ChangePasswordReqDto(email = email, code = code, newPassword = newPassword)
            val redisEntity =
                PasswordResetCodeRedisEntity(
                    email = email,
                    code = code,
                    verified = true,
                    ttl = 300,
                )

            every { passwordResetCodeRedisRepository.findById(email) } returns Optional.of(redisEntity)
            every { accountJpaRepository.findByEmail(email) } returns Optional.empty()

            When("비밀번호 변경을 요청하면") {
                Then("404 Not Found 예외가 발생한다") {
                    val exception =
                        shouldThrow<ExpectedException> {
                            service.execute(reqDto)
                        }

                    exception.message shouldBe "존재하지 않는 이메일입니다."
                }
            }
        }

        Given("이전 비밀번호와 동일한 비밀번호로") {
            val email = "user@gsm.hs.kr"
            val code = "12345678"
            val oldPassword = "oldPassword123!"
            val newPassword = "oldPassword123!"
            val reqDto = ChangePasswordReqDto(email = email, code = code, newPassword = newPassword)
            val redisEntity =
                PasswordResetCodeRedisEntity(
                    email = email,
                    code = code,
                    verified = true,
                    ttl = 300,
                )
            val account =
                AccountJpaEntity().apply {
                    this.email = email
                    this.password = "hashedOldPassword"
                }

            every { passwordResetCodeRedisRepository.findById(email) } returns Optional.of(redisEntity)
            every { accountJpaRepository.findByEmail(email) } returns Optional.of(account)
            every { passwordEncoder.matches(newPassword, account.password) } returns true

            When("비밀번호 변경을 요청하면") {
                Then("400 Bad Request 예외가 발생한다") {
                    val exception =
                        shouldThrow<ExpectedException> {
                            service.execute(reqDto)
                        }

                    exception.message shouldBe "이전 비밀번호와 동일한 비밀번호는 사용할 수 없습니다."
                }
            }
        }

        Given("검증된 인증 코드로") {
            val email = "user@gsm.hs.kr"
            val code = "12345678"
            val oldPassword = "oldPassword123!"
            val newPassword = "newPassword123!"
            val reqDto = ChangePasswordReqDto(email = email, code = code, newPassword = newPassword)
            val redisEntity =
                PasswordResetCodeRedisEntity(
                    email = email,
                    code = code,
                    verified = true,
                    ttl = 300,
                )
            val account =
                AccountJpaEntity().apply {
                    this.email = email
                    this.password = "hashedOldPassword"
                }
            val token1 =
                OauthRefreshTokenRedisEntity.of(
                    email = email,
                    clientId = "client1",
                    familyId = "family-1",
                    token = "token1",
                    scopes = emptySet(),
                    ttl = 3600,
                )
            val token2 =
                OauthRefreshTokenRedisEntity.of(
                    email = email,
                    clientId = "client2",
                    familyId = "family-2",
                    token = "token2",
                    scopes = emptySet(),
                    ttl = 3600,
                )

            every { passwordResetCodeRedisRepository.findById(email) } returns Optional.of(redisEntity)
            every { accountJpaRepository.findByEmail(email) } returns Optional.of(account)
            every { passwordEncoder.matches(newPassword, account.password) } returns false
            every { passwordEncoder.encode(newPassword) } returns "hashedNewPassword"
            every { accountJpaRepository.save(any()) } returns account
            every { oauthRefreshTokenRedisRepository.findAllByEmail(email) } returns listOf(token1, token2)
            every { oauthRefreshTokenRedisRepository.deleteAll(any<Iterable<OauthRefreshTokenRedisEntity>>()) } returns Unit
            every { idpSessionRedisRepository.findAllByEmail(email) } returns
                listOf(
                    IdpSessionRedisEntity(sessionId = "session-1", email = email, ttl = 28800),
                    IdpSessionRedisEntity(sessionId = "session-2", email = email, ttl = 28800),
                )
            every { idpSessionRedisRepository.deleteAll(any<Iterable<IdpSessionRedisEntity>>()) } returns Unit

            When("새 비밀번호로 변경하면") {
                service.execute(reqDto)

                Then("비밀번호가 변경되고 모든 작업이 수행된다") {
                    account.password shouldBe "hashedNewPassword"
                    verify(exactly = 1) { accountJpaRepository.save(account) }
                    verify(exactly = 1) { passwordResetCodeRedisRepository.deleteById(email) }
                    verify(exactly = 1) { oauthRefreshTokenRedisRepository.deleteAll(any<Iterable<OauthRefreshTokenRedisEntity>>()) }
                    verify(exactly = 1) { passwordEncoder.encode(newPassword) }
                    verify(exactly = 1) { passwordEncoder.matches(newPassword, "hashedOldPassword") }
                }

                Then("탈취된 쿠키로 인가가 이어지지 않도록 IdP 세션이 전부 삭제된다") {
                    val deletedSlot = slot<Iterable<IdpSessionRedisEntity>>()
                    verify(exactly = 1) { idpSessionRedisRepository.deleteAll(capture(deletedSlot)) }
                    deletedSlot.captured.map { it.sessionId } shouldBe listOf("session-1", "session-2")
                }
            }
        }

        Given("계정과 대소문자가 다르게 입력된 이메일로") {
            val typedEmail = "User@gsm.hs.kr"
            val accountEmail = "user@gsm.hs.kr"
            val account =
                AccountJpaEntity().apply {
                    this.email = accountEmail
                    this.password = "hashedOldPassword"
                }
            val sessions = listOf(IdpSessionRedisEntity(sessionId = "session-3", email = accountEmail, ttl = 28800))
            val devices = listOf(TrustedDeviceRedisEntity("device-1", accountEmail))
            val logins = listOf(MfaLoginRedisEntity("login-1", accountEmail, "state-1", ttl = 600))

            every { passwordResetCodeRedisRepository.findById(typedEmail) } returns
                Optional.of(PasswordResetCodeRedisEntity(email = typedEmail, code = "12345678", verified = true, ttl = 300))
            every { accountJpaRepository.findByEmail(typedEmail) } returns Optional.of(account)
            every { passwordEncoder.matches("newPassword456!", "hashedOldPassword") } returns false
            every { passwordEncoder.encode("newPassword456!") } returns "hashedNewPassword"
            every { accountJpaRepository.save(account) } returns account
            every { idpSessionRedisRepository.findAllByEmail(accountEmail) } returns sessions
            every { trustedDeviceRedisRepository.findAllByEmail(accountEmail) } returns devices
            every { mfaLoginRedisRepository.findAllByEmail(accountEmail) } returns logins

            When("새 비밀번호로 변경하면") {
                service.execute(ChangePasswordReqDto(email = typedEmail, code = "12345678", newPassword = "newPassword456!"))

                Then("계정의 세션·신뢰 기기·진행 중인 로그인이 모두 삭제된다") {
                    verify(exactly = 1) { idpSessionRedisRepository.deleteAll(sessions) }
                    verify(exactly = 1) { trustedDeviceRedisRepository.deleteAll(devices) }
                    verify(exactly = 1) { mfaLoginRedisRepository.deleteAll(logins) }
                }
            }
        }
    })
