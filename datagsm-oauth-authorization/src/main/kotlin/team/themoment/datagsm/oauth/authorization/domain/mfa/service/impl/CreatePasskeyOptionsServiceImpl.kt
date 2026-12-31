package team.themoment.datagsm.oauth.authorization.domain.mfa.service.impl

import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import team.themoment.datagsm.common.domain.account.repository.AccountJpaRepository
import team.themoment.datagsm.common.domain.mfa.dto.response.MfaChallengeResDto
import team.themoment.datagsm.common.domain.mfa.entity.constant.MfaChallengePurpose
import team.themoment.datagsm.common.domain.mfa.entity.constant.MfaMethod
import team.themoment.datagsm.oauth.authorization.domain.mfa.component.MfaChallengeManager
import team.themoment.datagsm.oauth.authorization.domain.mfa.component.MfaGuard
import team.themoment.datagsm.oauth.authorization.domain.mfa.component.PasskeyAuthenticator
import team.themoment.datagsm.oauth.authorization.domain.mfa.service.CreatePasskeyOptionsService
import team.themoment.datagsm.oauth.authorization.global.security.authentication.principal.OauthUserPrincipal
import team.themoment.sdk.exception.ExpectedException

@Service
class CreatePasskeyOptionsServiceImpl(
    private val mfaGuard: MfaGuard,
    private val accountJpaRepository: AccountJpaRepository,
    private val passkeyAuthenticator: PasskeyAuthenticator,
    private val mfaChallengeManager: MfaChallengeManager,
) : CreatePasskeyOptionsService {
    @Transactional(readOnly = true)
    override fun execute(principal: OauthUserPrincipal): MfaChallengeResDto {
        mfaGuard.require(principal)
        val account =
            accountJpaRepository
                .findByEmail(principal.email)
                .orElseThrow { ExpectedException("계정을 찾을 수 없습니다.", HttpStatus.NOT_FOUND) }
        val secret = passkeyAuthenticator.generateChallenge()
        val challenge =
            mfaChallengeManager.create(
                purpose = MfaChallengePurpose.PASSKEY_REGISTRATION,
                method = MfaMethod.PASSKEY,
                email = principal.email,
                boundTokenHash = principal.accessTokenHash,
                secret = secret,
            )

        return MfaChallengeResDto(
            challengeId = challenge.id,
            method = challenge.method,
            publicKey = passkeyAuthenticator.createRegistrationOptions(account, secret),
        )
    }
}
