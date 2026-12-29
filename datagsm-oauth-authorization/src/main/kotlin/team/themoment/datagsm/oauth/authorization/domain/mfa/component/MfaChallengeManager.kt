package team.themoment.datagsm.oauth.authorization.domain.mfa.component

import org.springframework.data.redis.core.RedisTemplate
import org.springframework.data.repository.findByIdOrNull
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import team.themoment.datagsm.common.domain.mfa.entity.MfaChallengeRedisEntity
import team.themoment.datagsm.common.domain.mfa.entity.constant.MfaChallengePurpose
import team.themoment.datagsm.common.domain.mfa.entity.constant.MfaMethod
import team.themoment.datagsm.common.domain.mfa.repository.MfaChallengeRedisRepository
import team.themoment.sdk.exception.ExpectedException
import java.util.UUID

@Component
class MfaChallengeManager(
    private val mfaChallengeRedisRepository: MfaChallengeRedisRepository,
    private val redisTemplate: RedisTemplate<String, String>,
) {
    fun create(
        purpose: MfaChallengePurpose,
        method: MfaMethod,
        email: String,
        boundTokenHash: String,
        secret: String,
    ): MfaChallengeRedisEntity =
        mfaChallengeRedisRepository.save(
            MfaChallengeRedisEntity(
                id = UUID.randomUUID().toString(),
                purpose = purpose,
                method = method,
                email = email,
                boundTokenHash = boundTokenHash,
                secret = secret,
                ttl = TTL_SECONDS,
            ),
        )

    fun get(
        id: String,
        purpose: MfaChallengePurpose,
        email: String,
        boundTokenHash: String,
    ): MfaChallengeRedisEntity =
        mfaChallengeRedisRepository
            .findByIdOrNull(id)
            ?.takeIf { it.purpose == purpose && it.email == email && it.boundTokenHash == boundTokenHash }
            ?: throw invalidChallenge()

    // DEL은 키를 실제로 지운 한 요청에만 true를 주므로, 동시에 들어온 요청 중 하나만 통과한다.
    fun consume(challenge: MfaChallengeRedisEntity) {
        if (!redisTemplate.delete("${MfaChallengeRedisEntity.KEYSPACE}:${challenge.id}")) {
            throw invalidChallenge()
        }
        // Spring Data가 따로 관리하는 ID 목록은 키를 직접 지우면 정리되지 않는다.
        redisTemplate.opsForSet().remove(MfaChallengeRedisEntity.KEYSPACE, challenge.id)
    }

    private fun invalidChallenge() = ExpectedException("만료되었거나 유효하지 않은 인증 요청입니다.", HttpStatus.NOT_FOUND)

    companion object {
        private const val TTL_SECONDS = 300L
    }
}
