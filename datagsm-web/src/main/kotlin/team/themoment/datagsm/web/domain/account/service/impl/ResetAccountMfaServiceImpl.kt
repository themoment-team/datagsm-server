package team.themoment.datagsm.web.domain.account.service.impl

import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import team.themoment.datagsm.common.domain.account.entity.constant.AccountRole
import team.themoment.datagsm.common.domain.account.repository.AccountJpaRepository
import team.themoment.datagsm.common.domain.mfa.repository.MfaChallengeRedisRepository
import team.themoment.datagsm.common.domain.mfa.repository.MfaProofRedisRepository
import team.themoment.datagsm.common.domain.mfa.repository.PasskeyJpaRepository
import team.themoment.datagsm.common.domain.mfa.repository.TrustedDeviceRedisRepository
import team.themoment.datagsm.common.domain.oauth.repository.IdpSessionRedisRepository
import team.themoment.datagsm.common.domain.oauth.repository.OauthRefreshTokenRedisRepository
import team.themoment.datagsm.web.domain.account.service.ResetAccountMfaService
import team.themoment.datagsm.web.global.security.provider.CurrentUserProvider
import team.themoment.sdk.exception.ExpectedException
import team.themoment.sdk.logging.logger.logger

@Service
class ResetAccountMfaServiceImpl(
    private val accountJpaRepository: AccountJpaRepository,
    private val currentUserProvider: CurrentUserProvider,
    private val passkeyJpaRepository: PasskeyJpaRepository,
    private val trustedDeviceRedisRepository: TrustedDeviceRedisRepository,
    private val idpSessionRedisRepository: IdpSessionRedisRepository,
    private val oauthRefreshTokenRedisRepository: OauthRefreshTokenRedisRepository,
    private val mfaChallengeRedisRepository: MfaChallengeRedisRepository,
    private val mfaProofRedisRepository: MfaProofRedisRepository,
) : ResetAccountMfaService {
    @Transactional
    override fun execute(accountId: Long) {
        val account =
            accountJpaRepository.findById(accountId).orElseThrow {
                ExpectedException("계정을 찾을 수 없습니다.", HttpStatus.NOT_FOUND)
            }
        val currentAccount = currentUserProvider.getCurrentAccount()

        if (account.id == currentAccount.id) {
            throw ExpectedException("본인의 추가 인증은 초기화할 수 없습니다.", HttpStatus.FORBIDDEN)
        }
        val canReset =
            when (currentAccount.role) {
                AccountRole.ROOT -> account.role != AccountRole.ROOT
                AccountRole.ADMIN -> account.role == AccountRole.USER
                AccountRole.USER -> false
            }
        if (!canReset) {
            throw ExpectedException("해당 계정의 추가 인증을 초기화할 권한이 없습니다.", HttpStatus.FORBIDDEN)
        }

        passkeyJpaRepository.deleteAllByAccountId(accountId)
        trustedDeviceRedisRepository.deleteAll(trustedDeviceRedisRepository.findAllByEmail(account.email))
        idpSessionRedisRepository.deleteAll(idpSessionRedisRepository.findAllByEmail(account.email))
        oauthRefreshTokenRedisRepository.deleteAll(oauthRefreshTokenRedisRepository.findAllByEmail(account.email))
        // 탈취된 access token에 남은 인증으로 공격자가 패스키를 다시 등록하지 못하게 한다.
        mfaChallengeRedisRepository.deleteAll(mfaChallengeRedisRepository.findAllByEmail(account.email))
        mfaProofRedisRepository.deleteAllByEmail(account.email)

        logger().info("Reset MFA of account {} by account {}", account.id, currentAccount.id)
    }
}
