package team.themoment.datagsm.common.domain.client.dto.request

// 인가 서버는 등록된 redirect URL 뒤에 '?' 또는 '&'로 code·state·error를 이어 붙인다.
// fragment(#)가 있으면 붙인 값이 fragment 안으로 들어가 클라이언트가 쿼리로 읽지 못하고(RFC 6749 3.1.2),
// 같은 이름의 파라미터가 이미 있으면 콜백에 값이 두 개가 되므로 등록 단계에서 막는다.
object RedirectUrlPattern {
    const val REGEX = "^(?!.*[?&](?:code|state|error)(?:[=&]|$))[^#]*$"
    const val MESSAGE = "Redirect URL에는 fragment(#)나 code·state·error 쿼리 파라미터를 넣을 수 없습니다."
}
