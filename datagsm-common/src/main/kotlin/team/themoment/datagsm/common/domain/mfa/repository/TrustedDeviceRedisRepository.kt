package team.themoment.datagsm.common.domain.mfa.repository

import org.springframework.data.repository.CrudRepository
import team.themoment.datagsm.common.domain.mfa.entity.TrustedDeviceRedisEntity

interface TrustedDeviceRedisRepository : CrudRepository<TrustedDeviceRedisEntity, String> {
    fun findAllByEmail(email: String): List<TrustedDeviceRedisEntity>
}
