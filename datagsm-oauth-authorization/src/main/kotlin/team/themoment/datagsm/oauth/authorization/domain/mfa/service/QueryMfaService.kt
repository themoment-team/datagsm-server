package team.themoment.datagsm.oauth.authorization.domain.mfa.service

import team.themoment.datagsm.common.domain.mfa.dto.response.MfaResDto
import team.themoment.datagsm.oauth.authorization.global.security.authentication.principal.OauthUserPrincipal

interface QueryMfaService {
    fun execute(principal: OauthUserPrincipal): MfaResDto
}
