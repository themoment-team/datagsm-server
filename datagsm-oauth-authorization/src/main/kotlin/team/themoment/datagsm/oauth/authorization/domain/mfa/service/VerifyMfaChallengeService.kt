package team.themoment.datagsm.oauth.authorization.domain.mfa.service

import team.themoment.datagsm.common.domain.mfa.dto.request.VerifyMfaChallengeReqDto
import team.themoment.datagsm.oauth.authorization.global.security.authentication.principal.OauthUserPrincipal

interface VerifyMfaChallengeService {
    fun execute(
        principal: OauthUserPrincipal,
        reqDto: VerifyMfaChallengeReqDto,
    )
}
