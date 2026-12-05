package team.themoment.datagsm.oauth.authorization.global.util

import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.util.UriComponentsBuilder
import java.net.URI

object OauthAuthorizeErrorRedirect {
    private const val ERROR_PAGE_PATH = "/oauth/error"

    // redirect_uri를 믿을 수 없을 때는 RFC 6749 4.1.2.1에 따라 클라이언트로 보내지 않고 프런트 오류 화면에서 끝낸다.
    fun toErrorPage(
        frontendUrl: String,
        error: String,
        clientId: String? = null,
    ): ResponseEntity<Void> {
        val errorPageUrl =
            UriComponentsBuilder
                .fromUriString(frontendUrl)
                .path(ERROR_PAGE_PATH)
                .toUriString()
        return found(OauthRedirectUri.appendQuery(errorPageUrl, "error" to error, "client_id" to clientId))
    }

    // error_description은 RFC 6749 4.1.2.1에서 선택 항목이고 ASCII만 허용하므로 보내지 않는다.
    fun toClient(
        redirectUri: String,
        error: String,
        state: String?,
    ): ResponseEntity<Void> = found(OauthRedirectUri.appendQuery(redirectUri, "error" to error, "state" to state))

    private fun found(location: String): ResponseEntity<Void> =
        ResponseEntity
            .status(HttpStatus.FOUND)
            .location(URI.create(location))
            .build()
}
