package team.themoment.datagsm.common.domain.oauth.entity

import org.springframework.data.annotation.Id
import org.springframework.data.redis.core.RedisHash
import org.springframework.data.redis.core.TimeToLive

@RedisHash("oauth_authorize_state")
data class OauthAuthorizeStateRedisEntity(
    @Id
    val token: String,
    val clientId: String,
    val redirectUri: String,
    val state: String?,
    val codeChallenge: String?,
    val codeChallengeMethod: String?,
    val scopes: Set<String>,
    val nonce: String? = null,
    // 로그인 POST는 BFF가 보내 브라우저 쿠키가 오지 않으므로, 브라우저가 직접 오는 인가 시작 때 읽어 둔다.
    val trustedDeviceHash: String? = null,
    @TimeToLive
    val ttl: Long = 600,
)
