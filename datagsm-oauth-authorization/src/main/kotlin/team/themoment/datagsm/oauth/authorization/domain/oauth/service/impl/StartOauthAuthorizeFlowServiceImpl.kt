package team.themoment.datagsm.oauth.authorization.domain.oauth.service.impl

import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.util.UriComponentsBuilder
import team.themoment.datagsm.common.domain.account.entity.AccountJpaEntity
import team.themoment.datagsm.common.domain.client.entity.constant.OAuthScope
import team.themoment.datagsm.common.domain.client.repository.ClientJpaRepository
import team.themoment.datagsm.common.domain.oauth.dto.request.OauthAuthorizeReqDto
import team.themoment.datagsm.common.domain.oauth.entity.OauthAuthorizeStateRedisEntity
import team.themoment.datagsm.common.domain.oauth.entity.constant.PkceChallengeMethod
import team.themoment.datagsm.common.domain.oauth.exception.OAuthException
import team.themoment.datagsm.common.domain.oauth.repository.OauthAuthorizeStateRedisRepository
import team.themoment.datagsm.common.domain.oauth.repository.OauthConsentJpaRepository
import team.themoment.datagsm.common.global.data.OauthEnvironment
import team.themoment.datagsm.common.global.security.util.OpaqueTokenHashUtil
import team.themoment.datagsm.oauth.authorization.domain.oauth.component.IdpSessionResolver
import team.themoment.datagsm.oauth.authorization.domain.oauth.service.IssueAuthorizationCodeService
import team.themoment.datagsm.oauth.authorization.domain.oauth.service.StartOauthAuthorizeFlowService
import team.themoment.datagsm.oauth.authorization.global.data.OauthJwtProvisionEnvironment
import team.themoment.datagsm.oauth.authorization.global.util.OauthAuthorizeErrorRedirect
import team.themoment.sdk.exception.ExpectedException
import team.themoment.sdk.logging.logger.logger
import java.net.URI
import java.util.UUID

@Service
class StartOauthAuthorizeFlowServiceImpl(
    private val clientJpaRepository: ClientJpaRepository,
    private val oauthEnvironment: OauthEnvironment,
    private val oauthAuthorizeStateRedisRepository: OauthAuthorizeStateRedisRepository,
    private val jwtEnvironment: OauthJwtProvisionEnvironment,
    private val idpSessionResolver: IdpSessionResolver,
    private val oauthConsentJpaRepository: OauthConsentJpaRepository,
    private val issueAuthorizationCodeService: IssueAuthorizationCodeService,
) : StartOauthAuthorizeFlowService {
    companion object {
        private const val LOGIN_PATH = "/oauth/authorize"
        private const val CONSENT_PATH = "/oauth/consent"
        private const val INVALID_REQUEST = "invalid_request"
        private const val INVALID_CLIENT = "invalid_client"
        private const val TEMPORARILY_UNAVAILABLE = "temporarily_unavailable"
        private val OPT_IN_SCOPE_NAMES = setOf(OAuthScope.CLUB_READ, OAuthScope.PROJECT_READ)

        // 오류 화면은 우리 도메인이라, 발급한 적 없는 형식의 문자열이 공지처럼 표시되지 않도록 발급 형식(UUID)일 때만 돌려준다.
        private val ISSUED_CLIENT_ID_FORMAT =
            Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")
    }

    @Transactional(readOnly = true)
    override fun execute(
        reqDto: OauthAuthorizeReqDto,
        sessionId: String?,
        trustedDeviceToken: String?,
    ): ResponseEntity<Void> {
        val clientId =
            reqDto.client_id?.takeIf { it.isNotBlank() }
                ?: return redirectToErrorPage(INVALID_REQUEST, "client_id는 필수입니다.")
        val redirectUri =
            reqDto.redirect_uri?.takeIf { it.isNotBlank() }
                ?: return redirectToErrorPage(INVALID_REQUEST, "redirect_uri는 필수입니다.")

        val client =
            clientJpaRepository.findById(clientId).orElse(null)
                ?: return redirectToErrorPage(
                    INVALID_CLIENT,
                    "존재하지 않는 클라이언트입니다.",
                    clientId.takeIf { ISSUED_CLIENT_ID_FORMAT.matches(it) },
                )

        if (!client.redirectUrls.contains(redirectUri)) {
            return redirectToErrorPage(INVALID_REQUEST, "등록되지 않은 redirect_uri입니다.")
        }

        // 여기부터는 redirect_uri가 검증되었으므로 RFC 6749 4.1.2.1에 따라 오류를 클라이언트에 돌려준다.
        return try {
            authorize(reqDto, sessionId, trustedDeviceToken, clientId, client.scopes, redirectUri)
        } catch (ex: OAuthException) {
            redirectToClient(ex.error, ex.errorDescription, redirectUri, reqDto.state)
        } catch (ex: ExpectedException) {
            if (ex.statusCode != HttpStatus.TOO_MANY_REQUESTS) throw ex
            redirectToClient(TEMPORARILY_UNAVAILABLE, ex.message, redirectUri, reqDto.state)
        }
    }

    private fun authorize(
        reqDto: OauthAuthorizeReqDto,
        sessionId: String?,
        trustedDeviceToken: String?,
        clientId: String,
        clientScopes: Set<String>,
        redirectUri: String,
    ): ResponseEntity<Void> {
        val state = reqDto.state
        val codeChallenge = reqDto.code_challenge
        val codeChallengeMethod = reqDto.code_challenge_method

        if (reqDto.response_type != "code") {
            throw OAuthException.UnsupportedResponseType("response_type은 'code'여야 합니다.")
        }

        if (codeChallenge != null) {
            val method =
                PkceChallengeMethod.fromOrNull(codeChallengeMethod)
                    ?: throw OAuthException.InvalidRequest("지원하지 않는 code_challenge_method입니다.")
            // plain은 discovery에서 내렸지만 기존 SP를 위해 받는다. 차단 전에 사용처를 파악하려고 남긴다.
            if (method == PkceChallengeMethod.PLAIN) {
                logger().warn("Accepted deprecated PKCE plain method for clientId {}", clientId)
            }
        }

        val requestedScopes =
            reqDto.scope
                ?.split(" ")
                ?.filter { it.isNotBlank() }
                ?.toSet()
        val resolvedScopes = resolveScopes(requestedScopes, clientScopes)

        val ssoAccount = idpSessionResolver.resolveEligibleAccount(sessionId)
        if (ssoAccount != null && hasConsentFor(ssoAccount, clientId, resolvedScopes)) {
            val redirectUrl =
                issueAuthorizationCodeService.execute(
                    email = ssoAccount.email,
                    clientId = clientId,
                    redirectUri = redirectUri,
                    state = state,
                    codeChallenge = codeChallenge,
                    codeChallengeMethod = codeChallengeMethod,
                    scopes = resolvedScopes,
                    nonce = reqDto.nonce,
                )
            return ResponseEntity
                .status(HttpStatus.FOUND)
                .location(URI.create(redirectUrl))
                .build()
        }

        val token = UUID.randomUUID().toString()

        val stateEntity =
            OauthAuthorizeStateRedisEntity(
                token = token,
                clientId = clientId,
                redirectUri = redirectUri,
                state = state,
                codeChallenge = codeChallenge,
                codeChallengeMethod = codeChallengeMethod,
                scopes = resolvedScopes,
                nonce = reqDto.nonce,
                trustedDeviceHash = trustedDeviceToken?.let(OpaqueTokenHashUtil::hash),
                ttl = oauthEnvironment.authorizeStateExpirationMs / 1000,
            )

        oauthAuthorizeStateRedisRepository.save(stateEntity)

        // 세션은 유효한데 동의만 없는 경우, 비밀번호를 다시 받을 이유가 없으므로 동의 화면으로 보낸다.
        // 세션 자체가 없거나 자격을 잃은 경우에만 로그인 폼으로 되돌린다.
        val frontendPath = if (ssoAccount != null) CONSENT_PATH else LOGIN_PATH

        val location =
            UriComponentsBuilder
                .fromUriString(oauthEnvironment.frontendUrl)
                .path(frontendPath)
                .queryParam("token", token)
                .build()
                .toUri()

        return ResponseEntity
            .status(HttpStatus.FOUND)
            .location(location)
            .build()
    }

    private fun redirectToErrorPage(
        error: String,
        description: String,
        clientId: String? = null,
    ): ResponseEntity<Void> {
        logger().warn("Rejected OAuth authorize request to error page with code {} and description {}", error, description)
        return OauthAuthorizeErrorRedirect.toErrorPage(oauthEnvironment.frontendUrl, error, clientId)
    }

    private fun redirectToClient(
        error: String,
        description: String?,
        redirectUri: String,
        state: String?,
    ): ResponseEntity<Void> {
        logger().warn("Rejected OAuth authorize request to client with code {} and description {}", error, description)
        return OauthAuthorizeErrorRedirect.toClient(redirectUri, error, state)
    }

    // 요청된 scope가 이미 동의 기록에 전부 포함되어 있는지 확인한다.
    // 하나라도 새 scope가 섞여 있으면 그 scope에 대한 동의를 다시 받아야 한다.
    private fun hasConsentFor(
        account: AccountJpaEntity,
        clientId: String,
        resolvedScopes: Set<String>,
    ): Boolean {
        val accountId = account.id ?: return false
        val consent =
            oauthConsentJpaRepository
                .findByAccountIdAndClientId(accountId, clientId)
                .orElse(null) ?: return false

        return consent.grantedScopes.containsAll(resolvedScopes)
    }

    // openid는 권한이 아니라 "id_token을 함께 달라"는 OIDC 프로토콜 지시자다.
    // tb_oauth_scope에도 client 등록 scope에도 없으므로 허용 검사에서 제외하고,
    // 요청에 있었다면 그대로 통과시킨다.
    private fun resolveScopes(
        requestedScopes: Set<String>?,
        clientScopes: Set<String>,
    ): Set<String> {
        if (requestedScopes == null) return defaultScopesForOmittedScope(clientScopes)

        val hasOpenid = OAuthScope.OPENID in requestedScopes
        val permissionScopes = requestedScopes - OAuthScope.OPENID

        val invalid = permissionScopes - clientScopes
        if (invalid.isNotEmpty()) {
            throw OAuthException.InvalidScope("클라이언트에 허용되지 않은 권한 범위가 포함되어 있습니다.")
        }

        val resolved =
            when {
                permissionScopes.isNotEmpty() -> permissionScopes
                hasOpenid -> defaultScopesForOpenidOnly(clientScopes)
                else -> defaultScopesForOmittedScope(clientScopes)
            }
        return if (hasOpenid) resolved + OAuthScope.OPENID else resolved
    }

    // scope 파라미터 미입력 시 세분화 이전과 같이 client의 허용 scope를 모두 부여하되, opt-in scope만 제외한다.
    // opt-in scope는 세분화 때 새로 생겨 기존 client가 가질 수 없었으므로, 기존 client는 이전과 동일한 scope를 받는다.
    // opt-in scope만 가진 client는 스코프 없는 토큰이 조용히 발급되는 것을 막기 위해 InvalidScope로 실패시킨다.
    private fun defaultScopesForOmittedScope(clientScopes: Set<String>): Set<String> {
        val applicationId = jwtEnvironment.datagsmApplicationId
        val optInScopes = OPT_IN_SCOPE_NAMES.map { "$applicationId:$it" }.toSet()
        val defaults = clientScopes - optInScopes
        if (defaults.isEmpty()) {
            throw OAuthException.InvalidScope("클라이언트에 기본으로 부여할 수 있는 권한 범위가 없습니다.")
        }
        return defaults
    }

    // openid만 요청한 것은 로그인 확인 수준의 최소 정보만 원한다는 뜻이므로 UserInfo 조회용 scope만 부여한다.
    // openid는 세분화 이후 도입되어 레거시 client가 없으므로, 생략 시처럼 client 전체 scope로 넓힐 이유가 없다.
    // account_read/student_read가 없는 client는 deprecated self_read로 대체하고, 그것도 없으면 InvalidScope로 실패시킨다.
    private fun defaultScopesForOpenidOnly(clientScopes: Set<String>): Set<String> {
        val applicationId = jwtEnvironment.datagsmApplicationId
        val defaults =
            setOf("$applicationId:${OAuthScope.ACCOUNT_READ}", "$applicationId:${OAuthScope.STUDENT_READ}")
                .intersect(clientScopes)
        if (defaults.isNotEmpty()) return defaults

        val legacySelfRead = "$applicationId:${OAuthScope.SELF_READ}"
        if (legacySelfRead in clientScopes) return setOf(legacySelfRead)

        throw OAuthException.InvalidScope("클라이언트에 기본으로 부여할 수 있는 권한 범위가 없습니다.")
    }
}
