package team.themoment.datagsm.oauth.authorization.domain.mfa.service

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.justRun
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.springframework.http.HttpStatus
import team.themoment.datagsm.common.domain.account.entity.AccountJpaEntity
import team.themoment.datagsm.common.domain.account.repository.AccountJpaRepository
import team.themoment.datagsm.common.domain.mfa.dto.request.CreateMfaLoginChallengeReqDto
import team.themoment.datagsm.common.domain.mfa.dto.request.VerifyMfaLoginReqDto
import team.themoment.datagsm.common.domain.mfa.dto.response.MfaChallengeResDto
import team.themoment.datagsm.common.domain.mfa.entity.MfaLoginRedisEntity
import team.themoment.datagsm.common.domain.mfa.entity.TrustedDeviceRedisEntity
import team.themoment.datagsm.common.domain.mfa.entity.constant.MfaChallengePurpose
import team.themoment.datagsm.common.domain.mfa.entity.constant.MfaMethod
import team.themoment.datagsm.common.domain.mfa.repository.MfaLoginRedisRepository
import team.themoment.datagsm.common.domain.mfa.repository.TrustedDeviceRedisRepository
import team.themoment.datagsm.common.domain.oauth.dto.internal.StudentDataEditInput
import team.themoment.datagsm.common.domain.oauth.entity.OauthAuthorizeStateRedisEntity
import team.themoment.datagsm.common.domain.oauth.repository.OauthAuthorizeStateRedisRepository
import team.themoment.datagsm.common.global.security.util.OpaqueTokenHashUtil
import team.themoment.datagsm.oauth.authorization.domain.mfa.component.MfaAuthenticator
import team.themoment.datagsm.oauth.authorization.domain.mfa.service.impl.CreateMfaLoginChallengeServiceImpl
import team.themoment.datagsm.oauth.authorization.domain.mfa.service.impl.DeleteTrustedDevicesServiceImpl
import team.themoment.datagsm.oauth.authorization.domain.mfa.service.impl.VerifyMfaLoginServiceImpl
import team.themoment.datagsm.oauth.authorization.domain.oauth.component.OauthLoginCompleter
import team.themoment.datagsm.oauth.authorization.global.security.authentication.principal.OauthUserPrincipal
import team.themoment.datagsm.oauth.authorization.global.template.EmailTemplate
import team.themoment.sdk.exception.ExpectedException
import java.util.Optional

class MfaLoginServiceTest :
    DescribeSpec({
        val email = "user@gsm.hs.kr"
        val boundTokenHash = OpaqueTokenHashUtil.hash("login-1")
        val account =
            AccountJpaEntity().apply {
                id = 1L
                this.email = email
            }
        val studentData = StudentDataEditInput(dormitoryRoomNumber = 301)
        val stateEntity = OauthAuthorizeStateRedisEntity("state-1", "client", "https://sp/callback", null, null, null, emptySet())

        lateinit var mfaLoginRedisRepository: MfaLoginRedisRepository
        lateinit var stateRepository: OauthAuthorizeStateRedisRepository
        lateinit var accountJpaRepository: AccountJpaRepository
        lateinit var mfaAuthenticator: MfaAuthenticator
        lateinit var oauthLoginCompleter: OauthLoginCompleter

        beforeEach {
            mfaLoginRedisRepository = mockk(relaxUnitFun = true)
            stateRepository = mockk()
            accountJpaRepository = mockk()
            mfaAuthenticator = mockk()
            oauthLoginCompleter = mockk()
            every { mfaLoginRedisRepository.findById("login-1") } returns
                Optional.of(MfaLoginRedisEntity("login-1", email, "state-1", studentData, 600))
            every { mfaLoginRedisRepository.findById("unknown") } returns Optional.empty()
            every { stateRepository.findById("state-1") } returns Optional.of(stateEntity)
            every { accountJpaRepository.findByEmail(email) } returns Optional.of(account)
        }

        describe("CreateMfaLoginChallengeService 클래스의") {
            describe("execute 메서드는") {
                fun execute(token: String) =
                    CreateMfaLoginChallengeServiceImpl(mfaLoginRedisRepository, accountJpaRepository, mfaAuthenticator)
                        .execute(CreateMfaLoginChallengeReqDto(token))

                it("로그인 용도로 이 로그인에만 묶인 챌린지를 요청해야 한다") {
                    val challenge = MfaChallengeResDto("challenge-1", MfaMethod.EMAIL, null)
                    every {
                        mfaAuthenticator.request(account, MfaChallengePurpose.LOGIN, boundTokenHash, EmailTemplate.MFA_LOGIN)
                    } returns challenge

                    execute("login-1") shouldBe challenge
                }

                it("비밀번호를 통과하지 않은 토큰이면 401 예외를 던지고 메일을 보내지 않아야 한다") {
                    shouldThrow<ExpectedException> { execute("unknown") }.statusCode shouldBe HttpStatus.UNAUTHORIZED
                    verify(exactly = 0) { mfaAuthenticator.request(any(), any(), any(), any()) }
                }
            }
        }

        describe("VerifyMfaLoginService 클래스의") {
            describe("execute 메서드는") {
                fun execute(
                    token: String = "login-1",
                    trustDevice: Boolean = false,
                ) = VerifyMfaLoginServiceImpl(
                    mfaLoginRedisRepository,
                    stateRepository,
                    accountJpaRepository,
                    mfaAuthenticator,
                    oauthLoginCompleter,
                ).execute(VerifyMfaLoginReqDto(token, "challenge-1", "12345678", trustDevice = trustDevice))

                context("추가 인증에 성공했을 때") {
                    it("보관한 입력값과 기기 신뢰 선택으로 로그인을 마치고 진행 중인 로그인을 지워야 한다") {
                        // Given
                        justRun {
                            mfaAuthenticator.verify(account, MfaChallengePurpose.LOGIN, boundTokenHash, "challenge-1", "12345678", null)
                        }
                        every { oauthLoginCompleter.complete(account, stateEntity, studentData, true) } returns "https://idp/handoff"

                        // When
                        val result = execute(trustDevice = true)

                        // Then
                        result.redirectUrl shouldBe "https://idp/handoff"
                        verifyOrder {
                            mfaAuthenticator.verify(any(), any(), any(), any(), any(), any())
                            oauthLoginCompleter.complete(any(), any(), any(), any())
                            mfaLoginRedisRepository.deleteById("login-1")
                        }
                    }
                }

                context("추가 인증에 실패했을 때") {
                    it("로그인을 완료하지 않고 다시 시도할 수 있게 남겨야 한다") {
                        // Given
                        every { mfaAuthenticator.verify(any(), any(), any(), any(), any(), any()) } throws
                            ExpectedException("실패", HttpStatus.BAD_REQUEST)

                        // When & Then
                        shouldThrow<ExpectedException> { execute() }.statusCode shouldBe HttpStatus.BAD_REQUEST
                        verify(exactly = 0) { oauthLoginCompleter.complete(any(), any(), any(), any()) }
                        verify(exactly = 0) { mfaLoginRedisRepository.deleteById(any()) }
                    }
                }

                context("로그인 토큰이나 인가 상태가 만료되었을 때") {
                    it("코드를 확인하지 않고 401 예외를 던져야 한다") {
                        shouldThrow<ExpectedException> { execute(token = "unknown") }.statusCode shouldBe HttpStatus.UNAUTHORIZED

                        every { stateRepository.findById("state-1") } returns Optional.empty()
                        shouldThrow<ExpectedException> { execute() }.statusCode shouldBe HttpStatus.UNAUTHORIZED

                        verify(exactly = 0) { mfaAuthenticator.verify(any(), any(), any(), any(), any(), any()) }
                    }
                }
            }
        }

        describe("DeleteTrustedDevicesService 클래스의") {
            describe("execute 메서드는") {
                it("본인 계정의 신뢰 기기를 모두 삭제해야 한다") {
                    // Given
                    val trustedDeviceRedisRepository = mockk<TrustedDeviceRedisRepository>(relaxUnitFun = true)
                    val devices = listOf(TrustedDeviceRedisEntity("a", email), TrustedDeviceRedisEntity("b", email))
                    every { trustedDeviceRedisRepository.findAllByEmail(email) } returns devices

                    // When
                    DeleteTrustedDevicesServiceImpl(trustedDeviceRedisRepository).execute(OauthUserPrincipal(email, "web", "hash"))

                    // Then
                    verify(exactly = 1) { trustedDeviceRedisRepository.deleteAll(devices) }
                }
            }
        }
    })
