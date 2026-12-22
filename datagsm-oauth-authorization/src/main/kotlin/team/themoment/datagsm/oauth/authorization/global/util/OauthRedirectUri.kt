package team.themoment.datagsm.oauth.authorization.global.util

import java.net.URLEncoder
import java.nio.charset.StandardCharsets

// 클라이언트로 보내는 주소는 등록된 redirect_uri 뒤에 '?' 또는 '&'로 쿼리를 이어 붙여 만든다.
// 핸드오프 검증(matchesRegistered)도 같은 규칙으로 판정하므로, 만드는 쪽과 검사하는 쪽을 이 파일에서 함께 관리한다.
object OauthRedirectUri {
    // state처럼 클라이언트가 임의로 넣는 값이 '&'나 '='로 다른 파라미터를 만들지 못하도록 모든 값을 인코딩한다.
    // 값이 null인 파라미터는 붙이지 않는다.
    fun appendQuery(
        uri: String,
        vararg params: Pair<String, String?>,
    ): String {
        val query =
            params
                .mapNotNull { (name, value) -> value?.let { "$name=${encode(it)}" } }
                .joinToString("&")
        if (query.isEmpty()) return uri
        return uri + (if (uri.contains('?')) '&' else '?') + query
    }

    // 등록 URI로 시작하고, 이어지는 문자가 appendQuery의 구분자('?' 또는 '&')인 경우에만 일치로 본다.
    // 접두사만 비교하면 https://example.com.attacker.io 같은 도메인 위조가 통과한다.
    fun matchesRegistered(
        redirectUrl: String,
        registeredUri: String,
    ): Boolean {
        if (!redirectUrl.startsWith(registeredUri)) return false
        val remainder = redirectUrl.substring(registeredUri.length)
        return remainder.isEmpty() || remainder[0] == '?' || remainder[0] == '&'
    }

    private fun encode(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8)
}
