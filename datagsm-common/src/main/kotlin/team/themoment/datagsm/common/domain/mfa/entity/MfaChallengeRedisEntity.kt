package team.themoment.datagsm.common.domain.mfa.entity

import org.springframework.data.annotation.Id
import org.springframework.data.redis.core.RedisHash
import org.springframework.data.redis.core.TimeToLive
import org.springframework.data.redis.core.index.Indexed
import team.themoment.datagsm.common.domain.mfa.entity.constant.MfaChallengePurpose
import team.themoment.datagsm.common.domain.mfa.entity.constant.MfaMethod

/**
 * 진행 중인 추가 인증 요청.
 *
 * secret은 method가 EMAIL이면 메일로 보낸 코드, PASSKEY이면 WebAuthn challenge(base64url)다.
 * boundTokenHash는 이 인증을 시작한 토큰의 해시로, 다른 세션이 결과를 가로채지 못하게 검증 때 대조한다.
 */
@RedisHash(MfaChallengeRedisEntity.KEYSPACE)
data class MfaChallengeRedisEntity(
    @Id
    val id: String,
    val purpose: MfaChallengePurpose,
    val method: MfaMethod,
    @Indexed
    val email: String,
    val boundTokenHash: String,
    val secret: String,
    @TimeToLive
    val ttl: Long,
) {
    companion object {
        const val KEYSPACE = "mfa_challenge"
    }
}
