package team.themoment.datagsm.oauth.authorization.domain.oauth.service.impl

import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import team.themoment.datagsm.common.domain.oauth.entity.OauthCodeRedisEntity
import team.themoment.datagsm.common.domain.oauth.repository.OauthCodeRedisRepository
import team.themoment.datagsm.common.global.data.OauthEnvironment
import team.themoment.datagsm.oauth.authorization.domain.oauth.service.IssueAuthorizationCodeService
import team.themoment.datagsm.oauth.authorization.global.security.service.OAuthClientRateLimitService
import team.themoment.datagsm.oauth.authorization.global.util.OauthRedirectUri
import team.themoment.sdk.exception.ExpectedException
import java.security.SecureRandom
import java.util.Base64

@Service
class IssueAuthorizationCodeServiceImpl(
    private val oauthCodeRedisRepository: OauthCodeRedisRepository,
    private val oauthClientRateLimitService: OAuthClientRateLimitService,
    private val oauthEnvironment: OauthEnvironment,
) : IssueAuthorizationCodeService {
    companion object {
        private val secureRandom = SecureRandom()
    }

    override fun execute(
        email: String,
        clientId: String,
        redirectUri: String,
        state: String?,
        codeChallenge: String?,
        codeChallengeMethod: String?,
        scopes: Set<String>,
        nonce: String?,
    ): String {
        // 코드 발급은 SSO(GET)와 로그인(POST) 양쪽에서 일어난다.
        // 한도를 발급 지점에 두어야 두 경로가 같은 정책을 따른다.
        val rateLimitResult = oauthClientRateLimitService.tryConsumeAndReturnRemaining(clientId)
        if (!rateLimitResult.consumed) {
            throw ExpectedException("요청 한도를 초과했습니다.", HttpStatus.TOO_MANY_REQUESTS)
        }

        val code = generateAuthorizationCode()

        oauthCodeRedisRepository.save(
            OauthCodeRedisEntity(
                email = email,
                clientId = clientId,
                redirectUri = redirectUri,
                codeChallenge = codeChallenge,
                codeChallengeMethod = codeChallengeMethod,
                scopes = scopes,
                nonce = nonce,
                code = code,
                ttl = oauthEnvironment.codeExpirationSeconds,
            ),
        )

        return OauthRedirectUri.appendQuery(redirectUri, "code" to code, "state" to state)
    }

    private fun generateAuthorizationCode(): String =
        Base64
            .getUrlEncoder()
            .withoutPadding()
            .encodeToString(ByteArray(22).also { secureRandom.nextBytes(it) })
}
