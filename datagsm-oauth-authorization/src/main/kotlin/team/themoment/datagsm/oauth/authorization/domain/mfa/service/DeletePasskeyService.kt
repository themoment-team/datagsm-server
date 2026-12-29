package team.themoment.datagsm.oauth.authorization.domain.mfa.service

import team.themoment.datagsm.oauth.authorization.global.security.authentication.principal.OauthUserPrincipal

interface DeletePasskeyService {
    fun execute(
        principal: OauthUserPrincipal,
        passkeyId: Long,
    )
}
