package team.themoment.datagsm.common.domain.oauth.entity

import org.springframework.data.annotation.Id
import org.springframework.data.redis.core.RedisHash
import org.springframework.data.redis.core.TimeToLive
import org.springframework.data.redis.core.index.Indexed

@RedisHash("oauthRefreshToken")
data class OauthRefreshTokenRedisEntity(
    @Id
    val id: String, // email:clientId:familyId 형식의 composite key
    @Indexed
    val email: String,
    @Indexed
    val clientId: String,
    val token: String,
    val scopes: Set<String>,
    @TimeToLive
    val ttl: Long,
    // 이 필드 없이 저장된 항목도 조회와 일괄 폐기에서 읽히므로 기본값이 필요하다.
    val issuedAt: Long = 0L,
) {
    companion object {
        fun idOf(
            email: String,
            clientId: String,
            familyId: String,
        ): String = "$email:$clientId:$familyId"

        fun of(
            email: String,
            clientId: String,
            familyId: String,
            token: String,
            scopes: Set<String>,
            ttl: Long,
        ): OauthRefreshTokenRedisEntity =
            OauthRefreshTokenRedisEntity(
                id = idOf(email, clientId, familyId),
                email = email,
                clientId = clientId,
                token = token,
                scopes = scopes,
                ttl = ttl,
                issuedAt = System.currentTimeMillis(),
            )
    }
}
