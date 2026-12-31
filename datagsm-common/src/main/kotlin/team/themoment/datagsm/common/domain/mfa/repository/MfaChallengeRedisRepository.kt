package team.themoment.datagsm.common.domain.mfa.repository

import org.springframework.data.repository.CrudRepository
import team.themoment.datagsm.common.domain.mfa.entity.MfaChallengeRedisEntity

interface MfaChallengeRedisRepository : CrudRepository<MfaChallengeRedisEntity, String> {
    fun findAllByEmail(email: String): List<MfaChallengeRedisEntity>
}
