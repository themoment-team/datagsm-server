package team.themoment.datagsm.oauth.authorization.domain.mfa.service

import team.themoment.datagsm.common.domain.mfa.dto.response.MfaChallengeResDto
import team.themoment.datagsm.oauth.authorization.global.security.authentication.principal.OauthUserPrincipal

interface CreatePasskeyOptionsService {
    fun execute(principal: OauthUserPrincipal): MfaChallengeResDto
}
