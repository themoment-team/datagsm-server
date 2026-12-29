package team.themoment.datagsm.common.domain.mfa.entity

import org.springframework.data.annotation.Id
import org.springframework.data.redis.core.RedisHash
import org.springframework.data.redis.core.TimeToLive
import org.springframework.data.redis.core.index.Indexed

/**
 * 로그인할 때 추가 인증을 생략할 기기. 비밀번호는 그대로 확인한다.
 */
@RedisHash("trusted_device")
data class TrustedDeviceRedisEntity(
    @Id
    val tokenHash: String,
    @Indexed
    val email: String,
    @TimeToLive
    val ttl: Long = TTL_SECONDS,
) {
    companion object {
        const val TTL_SECONDS = 30 * 24 * 60 * 60L
    }
}
