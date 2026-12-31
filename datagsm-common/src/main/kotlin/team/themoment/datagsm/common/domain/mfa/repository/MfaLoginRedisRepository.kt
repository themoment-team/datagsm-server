package team.themoment.datagsm.common.domain.mfa.repository

import org.springframework.data.repository.CrudRepository
import team.themoment.datagsm.common.domain.mfa.entity.MfaLoginRedisEntity

interface MfaLoginRedisRepository : CrudRepository<MfaLoginRedisEntity, String> {
    fun findAllByEmail(email: String): List<MfaLoginRedisEntity>
}
