package team.themoment.datagsm.oauth.authorization.domain.mfa.service

import team.themoment.datagsm.common.domain.mfa.dto.request.RegisterPasskeyReqDto
import team.themoment.datagsm.common.domain.mfa.dto.response.PasskeyResDto
import team.themoment.datagsm.oauth.authorization.global.security.authentication.principal.OauthUserPrincipal

interface RegisterPasskeyService {
    fun execute(
        principal: OauthUserPrincipal,
        reqDto: RegisterPasskeyReqDto,
    ): PasskeyResDto
}
