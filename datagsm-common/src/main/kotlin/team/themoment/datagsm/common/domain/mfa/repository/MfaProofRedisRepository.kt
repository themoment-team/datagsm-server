package team.themoment.datagsm.common.domain.mfa.repository

import org.springframework.data.redis.core.RedisTemplate
import org.springframework.stereotype.Repository
import java.time.Duration

/**
 * 추가 인증을 마쳤다는 증표.
 * 계정이 아니라 access token 단위라서, 사용자가 인증해도 같은 계정의 다른 세션은 통과하지 못한다.
 */
@Repository
class MfaProofRedisRepository(
    private val redisTemplate: RedisTemplate<String, String>,
) {
    fun save(
        accessTokenHash: String,
        email: String,
    ) {
        redisTemplate.opsForValue().set("$KEY_PREFIX$accessTokenHash", email, TTL)
    }

    fun exists(accessTokenHash: String): Boolean = redisTemplate.hasKey("$KEY_PREFIX$accessTokenHash")

    companion object {
        private const val KEY_PREFIX = "mfa_proof:"
        private val TTL = Duration.ofMinutes(10)
    }
}
