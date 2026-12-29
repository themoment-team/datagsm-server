package team.themoment.datagsm.oauth.authorization.domain.mfa.service

import team.themoment.datagsm.oauth.authorization.global.security.authentication.principal.OauthUserPrincipal

interface DeleteTrustedDevicesService {
    fun execute(principal: OauthUserPrincipal)
}
