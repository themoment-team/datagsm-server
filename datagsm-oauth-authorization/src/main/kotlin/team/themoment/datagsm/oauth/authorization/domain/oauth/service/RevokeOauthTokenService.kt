package team.themoment.datagsm.oauth.authorization.domain.oauth.service

import team.themoment.datagsm.common.domain.oauth.dto.request.Oauth2RevokeReqDto

interface RevokeOauthTokenService {
    fun execute(reqDto: Oauth2RevokeReqDto)
}
