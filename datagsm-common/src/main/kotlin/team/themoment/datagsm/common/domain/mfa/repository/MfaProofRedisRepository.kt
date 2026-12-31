package team.themoment.datagsm.common.domain.mfa.repository

import org.springframework.data.redis.core.RedisTemplate
import org.springframework.data.redis.core.ScanOptions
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

    // shortcut: 이메일 색인이 없어 전체 키를 훑는다. 관리자 초기화처럼 드문 작업이 아니라면 색인을 추가해야 한다.
    fun deleteAllByEmail(email: String) {
        redisTemplate
            .scan(
                ScanOptions
                    .scanOptions()
                    .match("$KEY_PREFIX*")
                    .count(SCAN_COUNT)
                    .build(),
            ).use { cursor ->
                cursor.asSequence().filter { redisTemplate.opsForValue().get(it) == email }.forEach { redisTemplate.delete(it) }
            }
    }

    companion object {
        private const val KEY_PREFIX = "mfa_proof:"
        private const val SCAN_COUNT = 500L
        private val TTL = Duration.ofMinutes(10)
    }
}
