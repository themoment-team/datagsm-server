package team.themoment.datagsm.oauth.authorization.domain.mfa.service.impl

import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import team.themoment.datagsm.common.domain.account.repository.AccountJpaRepository
import team.themoment.datagsm.common.domain.mfa.dto.response.MfaChallengeResDto
import team.themoment.datagsm.common.domain.mfa.entity.constant.MfaChallengePurpose
import team.themoment.datagsm.oauth.authorization.domain.mfa.component.MfaAuthenticator
import team.themoment.datagsm.oauth.authorization.domain.mfa.service.CreateMfaChallengeService
import team.themoment.datagsm.oauth.authorization.global.security.authentication.principal.OauthUserPrincipal
import team.themoment.datagsm.oauth.authorization.global.template.EmailTemplate
import team.themoment.sdk.exception.ExpectedException

@Service
class CreateMfaChallengeServiceImpl(
    private val accountJpaRepository: AccountJpaRepository,
    private val mfaAuthenticator: MfaAuthenticator,
) : CreateMfaChallengeService {
    @Transactional(readOnly = true)
    override fun execute(principal: OauthUserPrincipal): MfaChallengeResDto {
        val account =
            accountJpaRepository
                .findByEmail(principal.email)
                .orElseThrow { ExpectedException("계정을 찾을 수 없습니다.", HttpStatus.NOT_FOUND) }

        return mfaAuthenticator.request(account, MfaChallengePurpose.STEP_UP, principal.accessTokenHash, EmailTemplate.MFA)
    }
}
