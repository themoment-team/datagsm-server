package team.themoment.datagsm.oauth.authorization.domain.mfa.service

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.justRun
import io.mockk.mockk
import io.mockk.verify
import org.springframework.http.HttpStatus
import org.springframework.security.web.webauthn.api.Bytes
import team.themoment.datagsm.common.domain.account.entity.AccountJpaEntity
import team.themoment.datagsm.common.domain.account.repository.AccountJpaRepository
import team.themoment.datagsm.common.domain.mfa.dto.request.RegisterPasskeyReqDto
import team.themoment.datagsm.common.domain.mfa.entity.MfaChallengeRedisEntity
import team.themoment.datagsm.common.domain.mfa.entity.PasskeyJpaEntity
import team.themoment.datagsm.common.domain.mfa.entity.constant.MfaChallengePurpose
import team.themoment.datagsm.common.domain.mfa.entity.constant.MfaMethod
import team.themoment.datagsm.common.domain.mfa.repository.MfaProofRedisRepository
import team.themoment.datagsm.common.domain.mfa.repository.PasskeyJpaRepository
import team.themoment.datagsm.oauth.authorization.domain.mfa.component.MfaChallengeManager
import team.themoment.datagsm.oauth.authorization.domain.mfa.component.MfaGuard
import team.themoment.datagsm.oauth.authorization.domain.mfa.component.PasskeyAuthenticator
import team.themoment.datagsm.oauth.authorization.domain.mfa.service.impl.CreatePasskeyOptionsServiceImpl
import team.themoment.datagsm.oauth.authorization.domain.mfa.service.impl.DeletePasskeyServiceImpl
import team.themoment.datagsm.oauth.authorization.domain.mfa.service.impl.RegisterPasskeyServiceImpl
import team.themoment.datagsm.oauth.authorization.global.security.authentication.principal.OauthUserPrincipal
import team.themoment.datagsm.oauth.authorization.global.service.EmailSenderService
import team.themoment.datagsm.oauth.authorization.global.template.EmailTemplate
import team.themoment.sdk.exception.ExpectedException
import java.time.LocalDateTime
import java.util.Optional

class PasskeyManagementServiceTest :
    DescribeSpec({
        val email = "user@gsm.hs.kr"
        val principal = OauthUserPrincipal(email, "web", "hash-1")

        lateinit var mfaProofRedisRepository: MfaProofRedisRepository
        lateinit var accountJpaRepository: AccountJpaRepository
        lateinit var passkeyJpaRepository: PasskeyJpaRepository
        lateinit var emailSenderService: EmailSenderService
        lateinit var deletePasskeyService: DeletePasskeyService

        beforeEach {
            mfaProofRedisRepository = mockk()
            accountJpaRepository = mockk()
            passkeyJpaRepository = mockk()
            emailSenderService = mockk(relaxed = true)
            every { accountJpaRepository.findByEmail(email) } returns
                Optional.of(
                    AccountJpaEntity().apply {
                        id = 1L
                        this.email = email
                    },
                )
            deletePasskeyService =
                DeletePasskeyServiceImpl(MfaGuard(mfaProofRedisRepository), accountJpaRepository, passkeyJpaRepository, emailSenderService)
        }

        describe("CreatePasskeyOptionsService 클래스의") {
            describe("execute 메서드는") {
                context("현재 토큰의 증표가 없을 때") {
                    it("428 예외를 던져야 한다") {
                        // Given
                        every { mfaProofRedisRepository.exists("hash-1") } returns false
                        val service =
                            CreatePasskeyOptionsServiceImpl(MfaGuard(mfaProofRedisRepository), accountJpaRepository, mockk(), mockk())

                        // When & Then
                        shouldThrow<ExpectedException> { service.execute(principal) }.statusCode shouldBe HttpStatus.PRECONDITION_REQUIRED
                    }
                }
            }
        }

        describe("RegisterPasskeyService 클래스의") {
            describe("execute 메서드는") {
                val reqDto = RegisterPasskeyReqDto("challenge-1", "내 맥북", mapOf("id" to "credential"))
                val challenge =
                    MfaChallengeRedisEntity(
                        id = "challenge-1",
                        purpose = MfaChallengePurpose.PASSKEY_REGISTRATION,
                        method = MfaMethod.PASSKEY,
                        email = email,
                        boundTokenHash = "hash-1",
                        secret = "secret",
                        ttl = 300,
                    )
                lateinit var passkeyAuthenticator: PasskeyAuthenticator
                lateinit var mfaChallengeManager: MfaChallengeManager
                lateinit var registerPasskeyService: RegisterPasskeyService

                beforeEach {
                    passkeyAuthenticator = mockk()
                    mfaChallengeManager = mockk()
                    every {
                        mfaChallengeManager.get("challenge-1", MfaChallengePurpose.PASSKEY_REGISTRATION, email, "hash-1")
                    } returns challenge
                    registerPasskeyService =
                        RegisterPasskeyServiceImpl(
                            accountJpaRepository,
                            passkeyJpaRepository,
                            passkeyAuthenticator,
                            mfaChallengeManager,
                            emailSenderService,
                        )
                }

                context("등록용 챌린지가 유효할 때") {
                    it("패스키를 등록하고 메일로 알려야 한다") {
                        // Given
                        val credentialId = byteArrayOf(1, 2, 3)
                        justRun { mfaChallengeManager.consume(challenge) }
                        every { passkeyAuthenticator.register(any(), "secret", "내 맥북", reqDto.credential) } returns
                            mockk { every { this@mockk.credentialId } returns Bytes(credentialId) }
                        every { passkeyJpaRepository.findByCredentialId(credentialId) } returns
                            Optional.of(
                                PasskeyJpaEntity().apply {
                                    id = 10L
                                    label = "내 맥북"
                                    createdAt = LocalDateTime.now()
                                },
                            )

                        // When
                        val result = registerPasskeyService.execute(principal, reqDto)

                        // Then
                        result.id shouldBe 10L
                        verify(exactly = 1) { emailSenderService.sendEmail(email, EmailTemplate.PASSKEY_REGISTERED) }
                    }
                }

                context("다른 요청이 같은 챌린지를 먼저 사용했을 때") {
                    it("404 예외를 던지고 패스키를 저장하지 않아야 한다") {
                        // Given
                        every { mfaChallengeManager.consume(challenge) } throws ExpectedException("사용됨", HttpStatus.NOT_FOUND)

                        // When & Then
                        shouldThrow<ExpectedException> { registerPasskeyService.execute(principal, reqDto) }.statusCode shouldBe
                            HttpStatus.NOT_FOUND
                        verify(exactly = 0) { passkeyAuthenticator.register(any(), any(), any(), any()) }
                    }
                }
            }
        }

        describe("DeletePasskeyService 클래스의") {
            describe("execute 메서드는") {
                context("현재 토큰의 증표가 없을 때") {
                    it("428 예외를 던지고 삭제하지 않아야 한다") {
                        // Given
                        every { mfaProofRedisRepository.exists("hash-1") } returns false

                        // When & Then
                        shouldThrow<ExpectedException> { deletePasskeyService.execute(principal, 10L) }.statusCode shouldBe
                            HttpStatus.PRECONDITION_REQUIRED
                        verify(exactly = 0) { passkeyJpaRepository.delete(any()) }
                    }
                }

                context("증표가 있을 때") {
                    beforeEach { every { mfaProofRedisRepository.exists("hash-1") } returns true }

                    it("본인 패스키를 삭제하고 메일로 알려야 한다") {
                        // Given
                        val passkey = PasskeyJpaEntity()
                        every { passkeyJpaRepository.findByIdAndAccountId(10L, 1L) } returns Optional.of(passkey)
                        justRun { passkeyJpaRepository.delete(passkey) }

                        // When
                        deletePasskeyService.execute(principal, 10L)

                        // Then
                        verify(exactly = 1) { passkeyJpaRepository.delete(passkey) }
                        verify(exactly = 1) { emailSenderService.sendEmail(email, EmailTemplate.PASSKEY_DELETED, any()) }
                    }

                    it("다른 계정의 패스키면 404 예외를 던져야 한다") {
                        // Given
                        every { passkeyJpaRepository.findByIdAndAccountId(10L, 1L) } returns Optional.empty()

                        // When & Then
                        shouldThrow<ExpectedException> { deletePasskeyService.execute(principal, 10L) }.statusCode shouldBe
                            HttpStatus.NOT_FOUND
                    }
                }
            }
        }
    })
