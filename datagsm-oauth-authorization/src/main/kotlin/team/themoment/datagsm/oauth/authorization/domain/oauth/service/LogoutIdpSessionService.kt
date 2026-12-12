package team.themoment.datagsm.oauth.authorization.domain.oauth.service

import org.springframework.http.ResponseEntity
import team.themoment.datagsm.common.domain.oauth.dto.request.OauthLogoutReqDto

interface LogoutIdpSessionService {
    fun execute(
        sessionId: String?,
        reqDto: OauthLogoutReqDto?,
    ): ResponseEntity<Void>
}
