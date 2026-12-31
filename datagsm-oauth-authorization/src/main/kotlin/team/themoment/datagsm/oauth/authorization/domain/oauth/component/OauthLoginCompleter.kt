package team.themoment.datagsm.oauth.authorization.domain.oauth.component

import org.springframework.data.repository.findByIdOrNull
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import org.springframework.web.util.UriComponentsBuilder
import team.themoment.datagsm.common.domain.account.entity.AccountJpaEntity
import team.themoment.datagsm.common.domain.client.repository.ClientJpaRepository
import team.themoment.datagsm.common.domain.oauth.dto.internal.StudentDataEditInput
import team.themoment.datagsm.common.domain.oauth.entity.IdpSessionHandoffRedisEntity
import team.themoment.datagsm.common.domain.oauth.entity.IdpSessionRedisEntity
import team.themoment.datagsm.common.domain.oauth.entity.OauthAuthorizeStateRedisEntity
import team.themoment.datagsm.common.domain.oauth.repository.IdpSessionHandoffRedisRepository
import team.themoment.datagsm.common.domain.oauth.repository.IdpSessionRedisRepository
import team.themoment.datagsm.common.domain.oauth.repository.OauthAuthorizeStateRedisRepository
import team.themoment.datagsm.common.domain.oauth.repository.OauthConsentJpaRepository
import team.themoment.datagsm.common.global.data.OauthEnvironment
import team.themoment.datagsm.common.global.security.util.OpaqueTokenHashUtil
import team.themoment.datagsm.oauth.authorization.domain.oauth.service.IssueAuthorizationCodeService
import team.themoment.sdk.exception.ExpectedException
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID

/**
 * 본인 확인이 모두 끝난 로그인을 마무리한다.
 *
 * 비밀번호만으로 끝나는 로그인과 추가 인증까지 거치는 로그인이 같은 처리를 하도록 한곳에 모은다.
 * 인가 코드, SSO 세션, 동의 기록, 학생 정보 변경은 여기서만 만들어지므로 추가 인증 전에는 아무것도 남지 않는다.
 */
@Component
class OauthLoginCompleter(
    private val studentDataEditResolver: StudentDataEditResolver,
    private val oauthAuthorizeStateRedisRepository: OauthAuthorizeStateRedisRepository,
    private val idpSessionRedisRepository: IdpSessionRedisRepository,
    private val idpSessionHandoffRedisRepository: IdpSessionHandoffRedisRepository,
    private val oauthConsentJpaRepository: OauthConsentJpaRepository,
    private val clientJpaRepository: ClientJpaRepository,
    private val issueAuthorizationCodeService: IssueAuthorizationCodeService,
    private val oauthEnvironment: OauthEnvironment,
) {
    companion object {
        private val secureRandom = SecureRandom()
    }

    /** 브라우저가 최상위 이동으로 경유할 세션 핸드오프 주소를 반환한다. */
    fun complete(
        account: AccountJpaEntity,
        stateEntity: OauthAuthorizeStateRedisEntity,
        studentData: StudentDataEditInput,
        trustDevice: Boolean = false,
    ): String {
        studentDataEditResolver.resolve(account, studentData)

        val clientId = stateEntity.clientId
        val redirectUrl =
            issueAuthorizationCodeService.execute(
                email = account.email,
                clientId = clientId,
                redirectUri = stateEntity.redirectUri,
                state = stateEntity.state,
                codeChallenge = stateEntity.codeChallenge,
                codeChallengeMethod = stateEntity.codeChallengeMethod,
                scopes = stateEntity.scopes,
                nonce = stateEntity.nonce,
            )

        oauthAuthorizeStateRedisRepository.deleteById(stateEntity.token)

        val accountId = requireNotNull(account.id) { "Persisted account must have an id" }
        recordConsent(accountId, clientId, retainCurrentScopes(clientId, stateEntity.scopes))

        return createSessionHandoff(account.email, clientId, redirectUrl, trustDevice)
    }

    // BFF가 서버-투-서버로 호출하므로 이 응답에는 브라우저 쿠키를 심을 수 없다.
    // 세션을 만들어두고, 브라우저가 최상위 이동으로 경유할 일회용 티켓 URL을 돌려준다.
    // ticket은 로그·Referer에 남을 수 있으므로 verifier를 함께 발급하고 해시만 저장한다.
    private fun createSessionHandoff(
        email: String,
        clientId: String,
        redirectUrl: String,
        trustDevice: Boolean,
    ): String {
        val sessionId = UUID.randomUUID().toString()
        idpSessionRedisRepository.save(
            IdpSessionRedisEntity(
                sessionId = sessionId,
                email = email,
                // userAgent는 여기서 채우지 않는다. 이 요청은 BFF의 서버-투-서버 호출이라
                // User-Agent가 BFF의 것이다. 브라우저가 직접 오는 핸드오프 시점에 기록한다.
                createdAt = System.currentTimeMillis(),
                ttl = oauthEnvironment.idpSessionExpirationSeconds,
            ),
        )

        val ticket = generateOpaqueToken()
        val verifier = generateOpaqueToken()
        idpSessionHandoffRedisRepository.save(
            IdpSessionHandoffRedisEntity(
                ticket = ticket,
                verifierHash = OpaqueTokenHashUtil.hash(verifier),
                sessionId = sessionId,
                clientId = clientId,
                redirectUrl = redirectUrl,
                trustDevice = trustDevice,
                ttl = oauthEnvironment.idpSessionHandoffExpirationSeconds,
            ),
        )

        return UriComponentsBuilder
            .fromUriString(oauthEnvironment.issuerUrl)
            .path("/v1/oauth/authorize/session")
            .queryParam("ticket", ticket)
            .queryParam("verifier", verifier)
            .build()
            .toUriString()
    }

    // 동의 기록은 DB의 원자적 upsert에 맡긴다.
    //
    // 조회 후 없으면 insert하는 방식은 같은 (account, client)로 첫 로그인이 동시에
    // 들어올 때 둘 다 "없음"을 보고 insert해 uk_oauth_consent_account_client 위반이 난다.
    // 제약 위반을 잡아 같은 트랜잭션에서 재시도하는 것도 답이 아니다. flush 중 제약 위반이
    // 나면 영속성 컨텍스트를 더 이상 신뢰할 수 없고, REPEATABLE READ에서는 재조회가 다른
    // 트랜잭션이 방금 커밋한 행을 보지 못해 같은 예외를 다시 던질 수 있다.
    //
    // 이 자리에서 실패하면 특히 곤란하다. 인가 코드와 세션은 이미 Redis에 저장돼
    // 롤백되지 않으므로, 사용자는 500을 받는데 코드만 남는 상태가 된다.
    // 로그인·동의 도중 client에서 제거된 scope는 동의 기록에 남기지 않는다.
    // 남겨 두면 나중에 같은 scope가 다시 추가될 때 동의 화면 없이 통과된다.
    private fun retainCurrentScopes(
        clientId: String,
        scopes: Set<String>,
    ): Set<String> = clientJpaRepository.findByIdOrNull(clientId)?.retainCurrentScopes(scopes) ?: scopes

    private fun recordConsent(
        accountId: Long,
        clientId: String,
        scopes: Set<String>,
    ) {
        oauthConsentJpaRepository.upsertConsent(accountId, clientId)

        val consentId =
            oauthConsentJpaRepository.findIdByAccountIdAndClientId(accountId, clientId)
                ?: throw ExpectedException("동의 정보를 저장하지 못했습니다.", HttpStatus.INTERNAL_SERVER_ERROR)

        scopes.forEach { scope ->
            oauthConsentJpaRepository.addScopeIfAbsent(consentId, scope)
        }
    }

    private fun generateOpaqueToken(): String =
        Base64
            .getUrlEncoder()
            .withoutPadding()
            .encodeToString(ByteArray(22).also { secureRandom.nextBytes(it) })
}
