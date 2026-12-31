package team.themoment.datagsm.oauth.authorization.domain.oauth.service.impl

import org.springframework.data.repository.findByIdOrNull
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseCookie
import org.springframework.http.ResponseEntity
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import team.themoment.datagsm.common.domain.client.repository.ClientJpaRepository
import team.themoment.datagsm.common.domain.mfa.entity.TrustedDeviceRedisEntity
import team.themoment.datagsm.common.domain.mfa.repository.TrustedDeviceRedisRepository
import team.themoment.datagsm.common.domain.oauth.entity.IdpSessionHandoffRedisEntity
import team.themoment.datagsm.common.domain.oauth.exception.OAuthException
import team.themoment.datagsm.common.domain.oauth.repository.IdpSessionHandoffRedisRepository
import team.themoment.datagsm.common.domain.oauth.repository.IdpSessionRedisRepository
import team.themoment.datagsm.common.global.data.OauthEnvironment
import team.themoment.datagsm.common.global.security.util.IdpSessionCookieFactory
import team.themoment.datagsm.common.global.security.util.OpaqueTokenHashUtil
import team.themoment.datagsm.oauth.authorization.domain.oauth.service.CompleteIdpSessionHandoffService
import team.themoment.datagsm.oauth.authorization.global.util.OauthAuthorizeErrorRedirect
import team.themoment.datagsm.oauth.authorization.global.util.OauthRedirectUri
import team.themoment.datagsm.oauth.authorization.global.util.TrustedDeviceCookieFactory
import team.themoment.sdk.logging.logger.logger
import java.net.URI
import java.util.UUID

@Service
class CompleteIdpSessionHandoffServiceImpl(
    private val idpSessionHandoffRedisRepository: IdpSessionHandoffRedisRepository,
    private val idpSessionRedisRepository: IdpSessionRedisRepository,
    private val trustedDeviceRedisRepository: TrustedDeviceRedisRepository,
    private val clientJpaRepository: ClientJpaRepository,
    private val oauthEnvironment: OauthEnvironment,
) : CompleteIdpSessionHandoffService {
    companion object {
        private const val SEC_FETCH_MODE_NAVIGATE = "navigate"
        private val ALLOWED_SEC_FETCH_SITES = setOf("same-origin", "same-site", "cross-site", "none")
        private const val SESSION_EXPIRED = "session_expired"

        // User-Agent는 클라이언트가 임의로 채우는 값이라 길이를 제한한다.
        private const val MAX_USER_AGENT_LENGTH = 255
    }

    @Transactional(readOnly = true)
    override fun execute(
        ticket: String?,
        verifier: String?,
        secFetchSite: String?,
        secFetchMode: String?,
        userAgent: String?,
    ): ResponseEntity<Void> =
        try {
            handoff(ticket, verifier, secFetchSite, secFetchMode, userAgent)
        } catch (ex: OAuthException) {
            // 대부분 로그인 직후 새로고침이나 뒤로 가기라서, 프런트가 "다시 로그인"을 안내할 수 있게 한 코드로 보낸다.
            // 응답으로는 원인을 알 수 없으므로, 재사용 시도와 정상 만료를 구분할 수 있게 실패 지점마다 다른 사유를 남긴다.
            logger().warn("Rejected IdP session handoff with description {}", ex.errorDescription)
            OauthAuthorizeErrorRedirect.toErrorPage(oauthEnvironment.frontendUrl, SESSION_EXPIRED)
        }

    private fun handoff(
        ticket: String?,
        verifier: String?,
        secFetchSite: String?,
        secFetchMode: String?,
        userAgent: String?,
    ): ResponseEntity<Void> {
        verifyTopLevelNavigation(secFetchSite, secFetchMode)

        val handoff =
            ticket?.let { idpSessionHandoffRedisRepository.findByIdOrNull(it) }
                ?: throw OAuthException.InvalidRequest("인증 티켓이 없거나 만료되었습니다.")

        // ticket과 verifier는 같은 URL로 전달되므로 verifier만으로 유출을 막지는 못한다.
        // 로그 등에서 티켓 일부만 새어나간 경우를 위한 보조 방어이며,
        // 실질적인 재사용 차단은 위의 Sec-Fetch 검사와 일회용 소비가 담당한다.
        // 불일치해도 티켓을 삭제하지 않는다. 삭제하면 ticket만 아는 공격자가
        // 요청 한 번으로 정상 사용자의 로그인을 무효화할 수 있다.
        if (verifier == null || !OpaqueTokenHashUtil.matches(verifier, handoff.verifierHash)) {
            throw OAuthException.InvalidRequest("verifier가 일치하지 않습니다.")
        }

        // 티켓을 소비하기 전에 목적지를 먼저 검증한다.
        // 순서가 반대면 클라이언트의 redirect_uri가 바뀐 순간 티켓만 날아가고,
        // 이미 만들어둔 IdP 세션은 브라우저에 전달되지 못한 채 Redis에 남는다.
        verifyRedirectUrlStillAllowed(handoff)

        idpSessionHandoffRedisRepository.deleteById(handoff.ticket)

        recordUserAgent(handoff.sessionId, userAgent)

        val response =
            ResponseEntity
                .status(HttpStatus.FOUND)
                .header(
                    HttpHeaders.SET_COOKIE,
                    IdpSessionCookieFactory.issued(oauthEnvironment, handoff.sessionId).toString(),
                ).location(URI.create(handoff.redirectUrl))
        if (handoff.trustDevice) {
            trustDevice(handoff.sessionId)?.let { response.header(HttpHeaders.SET_COOKIE, it.toString()) }
        }
        return response.build()
    }

    // 로그인한 뒤 비밀번호가 바뀌었다면 세션이 지워져 있으므로, 그 로그인으로는 기기를 신뢰하지 않는다.
    private fun trustDevice(sessionId: String): ResponseCookie? {
        val session = idpSessionRedisRepository.findByIdOrNull(sessionId) ?: return null
        val token = UUID.randomUUID().toString()
        trustedDeviceRedisRepository.save(TrustedDeviceRedisEntity(tokenHash = OpaqueTokenHashUtil.hash(token), email = session.email))
        return TrustedDeviceCookieFactory.issued(token, oauthEnvironment.idpSessionCookieSecure)
    }

    // 세션을 만든 POST는 BFF의 서버-투-서버 호출이라 User-Agent가 BFF의 것이다.
    // 이 GET은 브라우저가 직접 보내므로, 사용자가 기기를 구분할 수 있는 값은 여기서만 얻을 수 있다.
    // 세션이 이미 만료됐다면 되살리지 않고 넘어간다.
    private fun recordUserAgent(
        sessionId: String,
        userAgent: String?,
    ) {
        if (userAgent.isNullOrBlank()) return

        val session = idpSessionRedisRepository.findByIdOrNull(sessionId) ?: return
        idpSessionRedisRepository.save(session.copy(userAgent = userAgent.take(MAX_USER_AGENT_LENGTH)))
    }

    // 핸드오프 URL은 로그·Referer·브라우저 히스토리에 남기 때문에, 나중에 그 URL을 입수한
    // 공격자가 다시 열어보는 것을 막아야 한다. 실질적인 방어는 Sec-Fetch-Mode로, <img>·fetch·iframe
    // 같은 재사용 시도는 navigate가 아니라 여기서 걸린다.
    // 출처(Sec-Fetch-Site)는 제한하지 않는다. SP가 백엔드와 다른 도메인에 있으면 정상 로그인도
    // cross-site로 오기 때문이다.
    // 헤더를 보내지 않는 구형 브라우저는 정상 로그인을 막지 않도록 설정으로 통과시킬 수 있다.
    private fun verifyTopLevelNavigation(
        secFetchSite: String?,
        secFetchMode: String?,
    ) {
        if (secFetchSite == null && secFetchMode == null) {
            if (oauthEnvironment.idpSessionHandoffRequireFetchMetadata) {
                throw OAuthException.InvalidRequest("Sec-Fetch 헤더가 없습니다.")
            }
            return
        }

        if (secFetchMode != null && secFetchMode != SEC_FETCH_MODE_NAVIGATE) {
            throw OAuthException.InvalidRequest("최상위 탐색이 아닌 요청입니다.")
        }

        if (secFetchSite != null && secFetchSite !in ALLOWED_SEC_FETCH_SITES) {
            throw OAuthException.InvalidRequest("허용되지 않은 Sec-Fetch-Site입니다.")
        }
    }

    // 저장 시점에 화이트리스트를 통과했더라도, Location으로 내보내기 직전에 다시 확인해
    // 오픈 리다이렉트가 성립하지 않도록 한다.
    // 검증에 실패하면 쓰이지 못할 세션이 남지 않도록 티켓과 세션을 함께 정리한다.
    private fun verifyRedirectUrlStillAllowed(handoff: IdpSessionHandoffRedisEntity) {
        val client =
            clientJpaRepository
                .findById(handoff.clientId)
                .orElseGet { null }
                ?: throw discardHandoff(handoff, "존재하지 않는 클라이언트입니다.")

        if (client.redirectUrls.none { OauthRedirectUri.matchesRegistered(handoff.redirectUrl, it) }) {
            throw discardHandoff(handoff, "등록되지 않은 redirect_uri입니다.")
        }
    }

    private fun discardHandoff(
        handoff: IdpSessionHandoffRedisEntity,
        message: String,
    ): OAuthException.InvalidRequest {
        idpSessionHandoffRedisRepository.deleteById(handoff.ticket)
        idpSessionRedisRepository.deleteById(handoff.sessionId)
        return OAuthException.InvalidRequest(message)
    }
}
