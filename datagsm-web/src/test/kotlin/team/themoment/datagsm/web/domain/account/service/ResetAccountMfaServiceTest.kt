package team.themoment.datagsm.web.domain.account.service

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.springframework.http.HttpStatus
import team.themoment.datagsm.common.domain.account.entity.AccountJpaEntity
import team.themoment.datagsm.common.domain.account.entity.constant.AccountRole
import team.themoment.datagsm.common.domain.account.repository.AccountJpaRepository
import team.themoment.datagsm.common.domain.mfa.entity.MfaChallengeRedisEntity
import team.themoment.datagsm.common.domain.mfa.entity.TrustedDeviceRedisEntity
import team.themoment.datagsm.common.domain.mfa.repository.MfaChallengeRedisRepository
import team.themoment.datagsm.common.domain.mfa.repository.MfaProofRedisRepository
import team.themoment.datagsm.common.domain.mfa.repository.PasskeyJpaRepository
import team.themoment.datagsm.common.domain.mfa.repository.TrustedDeviceRedisRepository
import team.themoment.datagsm.common.domain.oauth.entity.IdpSessionRedisEntity
import team.themoment.datagsm.common.domain.oauth.entity.OauthRefreshTokenRedisEntity
import team.themoment.datagsm.common.domain.oauth.repository.IdpSessionRedisRepository
import team.themoment.datagsm.common.domain.oauth.repository.OauthRefreshTokenRedisRepository
import team.themoment.datagsm.web.domain.account.service.impl.ResetAccountMfaServiceImpl
import team.themoment.datagsm.web.global.security.provider.CurrentUserProvider
import team.themoment.sdk.exception.ExpectedException
import java.util.Optional

class ResetAccountMfaServiceTest :
    DescribeSpec({
        val targetEmail = "target@gsm.hs.kr"

        lateinit var passkeyJpaRepository: PasskeyJpaRepository
        lateinit var trustedDeviceRedisRepository: TrustedDeviceRedisRepository
        lateinit var idpSessionRedisRepository: IdpSessionRedisRepository
        lateinit var oauthRefreshTokenRedisRepository: OauthRefreshTokenRedisRepository
        lateinit var mfaChallengeRedisRepository: MfaChallengeRedisRepository
        lateinit var mfaProofRedisRepository: MfaProofRedisRepository

        beforeEach {
            passkeyJpaRepository = mockk(relaxUnitFun = true)
            trustedDeviceRedisRepository = mockk(relaxUnitFun = true)
            idpSessionRedisRepository = mockk(relaxUnitFun = true)
            oauthRefreshTokenRedisRepository = mockk(relaxUnitFun = true)
            mfaChallengeRedisRepository = mockk(relaxUnitFun = true)
            mfaProofRedisRepository = mockk(relaxUnitFun = true)
        }

        fun account(
            id: Long,
            role: AccountRole,
        ) = AccountJpaEntity().apply {
            this.id = id
            this.role = role
            email = targetEmail
        }

        fun execute(
            current: AccountJpaEntity,
            target: AccountJpaEntity?,
        ) {
            val accountJpaRepository = mockk<AccountJpaRepository>()
            val currentUserProvider = mockk<CurrentUserProvider>()
            every { accountJpaRepository.findById(1L) } returns Optional.ofNullable(target)
            every { currentUserProvider.getCurrentAccount() } returns current
            ResetAccountMfaServiceImpl(
                accountJpaRepository,
                currentUserProvider,
                passkeyJpaRepository,
                trustedDeviceRedisRepository,
                idpSessionRedisRepository,
                oauthRefreshTokenRedisRepository,
                mfaChallengeRedisRepository,
                mfaProofRedisRepository,
            ).execute(1L)
        }

        describe("ResetAccountMfaService 클래스의") {
            describe("execute 메서드는") {
                context("초기화할 수 있는 계정이면") {
                    listOf(
                        AccountRole.ADMIN to AccountRole.USER,
                        AccountRole.ROOT to AccountRole.USER,
                        AccountRole.ROOT to AccountRole.ADMIN,
                    ).forEach { (currentRole, targetRole) ->
                        it("$currentRole 계정이 $targetRole 계정의 인증 수단과 로그인 상태를 모두 지워야 한다") {
                            // Given
                            val devices = listOf(mockk<TrustedDeviceRedisEntity>())
                            val sessions = listOf(mockk<IdpSessionRedisEntity>())
                            val tokens = listOf(mockk<OauthRefreshTokenRedisEntity>())
                            val challenges = listOf(mockk<MfaChallengeRedisEntity>())
                            every { trustedDeviceRedisRepository.findAllByEmail(targetEmail) } returns devices
                            every { idpSessionRedisRepository.findAllByEmail(targetEmail) } returns sessions
                            every { oauthRefreshTokenRedisRepository.findAllByEmail(targetEmail) } returns tokens
                            every { mfaChallengeRedisRepository.findAllByEmail(targetEmail) } returns challenges

                            // When
                            execute(account(2L, currentRole), account(1L, targetRole))

                            // Then
                            verify(exactly = 1) {
                                passkeyJpaRepository.deleteAllByAccountId(1L)
                                trustedDeviceRedisRepository.deleteAll(devices)
                                idpSessionRedisRepository.deleteAll(sessions)
                                oauthRefreshTokenRedisRepository.deleteAll(tokens)
                                mfaChallengeRedisRepository.deleteAll(challenges)
                                mfaProofRedisRepository.deleteAllByEmail(targetEmail)
                            }
                        }
                    }
                }

                context("초기화할 수 없는 계정이면") {
                    listOf(
                        Triple("본인 계정", account(1L, AccountRole.ROOT), account(1L, AccountRole.ROOT)),
                        Triple("ADMIN이 다른 ADMIN", account(2L, AccountRole.ADMIN), account(1L, AccountRole.ADMIN)),
                        Triple("ADMIN이 ROOT", account(2L, AccountRole.ADMIN), account(1L, AccountRole.ROOT)),
                        Triple("ROOT가 다른 ROOT", account(2L, AccountRole.ROOT), account(1L, AccountRole.ROOT)),
                        Triple("권한이 회수된 계정이 USER", account(2L, AccountRole.USER), account(1L, AccountRole.USER)),
                    ).forEach { (name, current, target) ->
                        it("$name 초기화를 시도하면 403 예외를 던지고 아무것도 지우지 않아야 한다") {
                            shouldThrow<ExpectedException> { execute(current, target) }.statusCode shouldBe HttpStatus.FORBIDDEN
                            verify(exactly = 0) { passkeyJpaRepository.deleteAllByAccountId(any()) }
                            verify(exactly = 0) { idpSessionRedisRepository.deleteAll(any()) }
                        }
                    }

                    it("없는 계정이면 404 예외를 던져야 한다") {
                        shouldThrow<ExpectedException> { execute(account(2L, AccountRole.ROOT), null) }.statusCode shouldBe
                            HttpStatus.NOT_FOUND
                    }
                }
            }
        }
    })
