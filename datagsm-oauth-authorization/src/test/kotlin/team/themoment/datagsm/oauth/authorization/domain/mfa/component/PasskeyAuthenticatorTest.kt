package team.themoment.datagsm.oauth.authorization.domain.mfa.component

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.maps.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.mockk.every
import io.mockk.mockk
import org.springframework.dao.DataAccessResourceFailureException
import org.springframework.http.HttpStatus
import team.themoment.datagsm.common.domain.account.entity.AccountJpaEntity
import team.themoment.datagsm.common.domain.account.repository.AccountJpaRepository
import team.themoment.datagsm.common.domain.mfa.entity.PasskeyJpaEntity
import team.themoment.datagsm.common.domain.mfa.repository.PasskeyJpaRepository
import team.themoment.datagsm.oauth.authorization.global.data.MfaEnvironment
import team.themoment.sdk.exception.ExpectedException
import java.util.Optional

class PasskeyAuthenticatorTest :
    DescribeSpec({
        val rpId = "datagsm.kr"
        val origin = "https://client.datagsm.kr"

        fun account(id: Long) =
            AccountJpaEntity().apply {
                this.id = id
                email = "user$id@gsm.hs.kr"
            }

        val owner = account(1L)
        val other = account(2L)

        lateinit var passkeys: MutableList<PasskeyJpaEntity>
        lateinit var passkeyJpaRepository: PasskeyJpaRepository
        lateinit var passkeyAuthenticator: PasskeyAuthenticator
        lateinit var device: SoftwareAuthenticator

        beforeEach {
            passkeys = mutableListOf()
            passkeyJpaRepository = mockk()
            every { passkeyJpaRepository.findByCredentialId(any()) } answers
                { Optional.ofNullable(passkeys.find { it.credentialId.contentEquals(firstArg<ByteArray>()) }) }
            every { passkeyJpaRepository.findAllByAccountId(any()) } answers { passkeys.filter { it.accountId == firstArg<Long>() } }
            every { passkeyJpaRepository.save(any()) } answers
                { firstArg<PasskeyJpaEntity>().also { if (it !in passkeys) passkeys.add(it) } }
            val accountJpaRepository = mockk<AccountJpaRepository>()
            every { accountJpaRepository.findById(1L) } returns Optional.of(owner)
            every { accountJpaRepository.findById(2L) } returns Optional.of(other)

            passkeyAuthenticator =
                PasskeyAuthenticator(
                    PasskeyUserEntityRepository(accountJpaRepository),
                    PasskeyCredentialRepository(passkeyJpaRepository),
                    MfaEnvironment(enabled = false, rpId = rpId, allowedOrigins = setOf(origin), allowedClientIds = setOf("web")),
                )
            device = SoftwareAuthenticator(rpId, origin)
        }

        fun register(
            account: AccountJpaEntity,
            device: SoftwareAuthenticator,
        ) {
            val challenge = passkeyAuthenticator.generateChallenge()
            passkeyAuthenticator.register(account, challenge, "내 기기", device.create(challenge))
        }

        describe("PasskeyAuthenticator 클래스의") {
            describe("createRegistrationOptions 메서드는") {
                context("이미 등록한 패스키가 있을 때") {
                    it("본인 확인을 필수로 요구하고 같은 기기를 제외해야 한다") {
                        // Given
                        register(owner, device)

                        // When
                        val options = passkeyAuthenticator.createRegistrationOptions(owner, "Y2hhbGxlbmdl")

                        // Then
                        options shouldContain ("challenge" to "Y2hhbGxlbmdl")
                        (options["authenticatorSelection"] as Map<*, *>)["userVerification"] shouldBe "required"
                        (options["excludeCredentials"] as List<*>).size shouldBe 1
                    }
                }
            }

            describe("createAuthenticationOptions 메서드는") {
                context("다른 계정에도 패스키가 있을 때") {
                    it("본인 확인을 필수로 요구하고 자기 패스키만 허용해야 한다") {
                        // Given
                        register(owner, device)
                        register(other, SoftwareAuthenticator(rpId, origin))

                        // When
                        val options = passkeyAuthenticator.createAuthenticationOptions(owner, "Y2hhbGxlbmdl")

                        // Then
                        options shouldContain ("userVerification" to "required")
                        options shouldContain ("rpId" to rpId)
                        (options["allowCredentials"] as List<*>).size shouldBe 1
                    }
                }
            }

            describe("register 메서드는") {
                context("올바른 응답을 받았을 때") {
                    it("모르는 transport는 무시하고 계정에 패스키를 저장해야 한다") {
                        // When
                        register(owner, device)

                        // Then
                        passkeys.single().accountId shouldBe 1L
                        passkeys.single().label shouldBe "내 기기"
                        passkeys.single().transports shouldBe setOf("internal")
                        passkeys.single().lastUsedAt shouldBe null
                    }
                }

                context("지문이나 PIN 확인 없이 만든 응답일 때") {
                    it("400 예외를 던지고 저장하지 않아야 한다") {
                        // Given
                        val challenge = passkeyAuthenticator.generateChallenge()

                        // When
                        val exception =
                            shouldThrow<ExpectedException> {
                                passkeyAuthenticator.register(owner, challenge, "내 기기", device.create(challenge, userVerified = false))
                            }

                        // Then
                        exception.statusCode shouldBe HttpStatus.BAD_REQUEST
                        passkeys.size shouldBe 0
                    }
                }

                context("허용하지 않은 주소에서 만든 응답일 때") {
                    it("400 예외를 던져야 한다") {
                        // Given
                        val challenge = passkeyAuthenticator.generateChallenge()
                        val phishing = SoftwareAuthenticator(rpId, "https://evil.example.com")

                        // When & Then
                        shouldThrow<ExpectedException> {
                            passkeyAuthenticator.register(owner, challenge, "내 기기", phishing.create(challenge))
                        }.statusCode shouldBe HttpStatus.BAD_REQUEST
                    }
                }

                context("형식이 잘못된 응답일 때") {
                    it("400 예외를 던져야 한다") {
                        listOf(emptyMap(), mapOf("id" to 1, "rawId" to "%%", "response" to "x")).forEach { credential ->
                            shouldThrow<ExpectedException> {
                                passkeyAuthenticator.register(owner, "Y2hhbGxlbmdl", "내 기기", credential)
                            }.statusCode shouldBe HttpStatus.BAD_REQUEST
                        }
                    }
                }
            }

            describe("authenticate 메서드는") {
                context("등록한 패스키로 서명했을 때") {
                    it("통과시키고 사용 시각과 서명 횟수를 갱신해야 한다") {
                        // Given
                        register(owner, device)
                        val before = passkeys.single().signatureCount
                        val challenge = passkeyAuthenticator.generateChallenge()

                        // When
                        passkeyAuthenticator.authenticate(owner, challenge, device.get(challenge))

                        // Then
                        passkeys.single().lastUsedAt shouldNotBe null
                        passkeys.single().signatureCount shouldBe before + 1
                    }
                }

                context("서명 횟수를 세지 않는 동기화 패스키일 때") {
                    it("여러 번 인증해도 통과시켜야 한다") {
                        // Given
                        val syncedDevice = SoftwareAuthenticator(rpId, origin, countsSignatures = false)
                        register(owner, syncedDevice)

                        // When
                        repeat(2) {
                            val challenge = passkeyAuthenticator.generateChallenge()
                            passkeyAuthenticator.authenticate(owner, challenge, syncedDevice.get(challenge))
                        }

                        // Then
                        passkeys.single().signatureCount shouldBe 0
                    }
                }

                context("서명 횟수가 저장된 값보다 작을 때") {
                    it("복제된 기기로 보고 400 예외를 던지며 저장된 횟수를 유지해야 한다") {
                        // Given
                        register(owner, device)
                        passkeys.single().signatureCount = 50
                        val challenge = passkeyAuthenticator.generateChallenge()

                        // When & Then
                        shouldThrow<ExpectedException> {
                            passkeyAuthenticator.authenticate(owner, challenge, device.get(challenge))
                        }.statusCode shouldBe HttpStatus.BAD_REQUEST
                        passkeys.single().signatureCount shouldBe 50
                        passkeys.single().lastUsedAt shouldBe null
                    }
                }

                context("지문이나 PIN 확인 없이 서명했을 때") {
                    it("400 예외를 던져야 한다") {
                        // Given
                        register(owner, device)
                        val challenge = passkeyAuthenticator.generateChallenge()

                        // When & Then
                        shouldThrow<ExpectedException> {
                            passkeyAuthenticator.authenticate(owner, challenge, device.get(challenge, userVerified = false))
                        }.statusCode shouldBe HttpStatus.BAD_REQUEST
                    }
                }

                context("다른 요청의 challenge로 서명했을 때") {
                    it("400 예외를 던져야 한다") {
                        // Given
                        register(owner, device)

                        // When & Then
                        shouldThrow<ExpectedException> {
                            passkeyAuthenticator.authenticate(
                                owner,
                                passkeyAuthenticator.generateChallenge(),
                                device.get(passkeyAuthenticator.generateChallenge()),
                            )
                        }.statusCode shouldBe HttpStatus.BAD_REQUEST
                    }
                }

                listOf(true, false).forEach { ownerHasPasskey ->
                    context("다른 계정의 패스키로 서명했고 본인 패스키 등록 여부가 $ownerHasPasskey 일 때") {
                        it("400 예외를 던져야 한다") {
                            // Given
                            if (ownerHasPasskey) register(owner, SoftwareAuthenticator(rpId, origin))
                            register(other, device)
                            val challenge = passkeyAuthenticator.generateChallenge()

                            // When & Then
                            shouldThrow<ExpectedException> {
                                passkeyAuthenticator.authenticate(owner, challenge, device.get(challenge))
                            }.statusCode shouldBe HttpStatus.BAD_REQUEST
                        }
                    }
                }

                context("DB에 장애가 있을 때") {
                    it("잘못된 패스키로 바꾸지 않고 원래 예외를 던져야 한다") {
                        // Given
                        every { passkeyJpaRepository.findByCredentialId(any()) } throws DataAccessResourceFailureException("down")

                        // When & Then
                        shouldThrow<DataAccessResourceFailureException> {
                            passkeyAuthenticator.authenticate(owner, "Y2hhbGxlbmdl", device.get("Y2hhbGxlbmdl"))
                        }
                    }
                }
            }
        }
    })
