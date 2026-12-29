package team.themoment.datagsm.common.domain.mfa.repository

import org.springframework.data.jpa.repository.JpaRepository
import team.themoment.datagsm.common.domain.mfa.entity.PasskeyJpaEntity
import java.util.Optional

interface PasskeyJpaRepository : JpaRepository<PasskeyJpaEntity, Long> {
    fun findByCredentialId(credentialId: ByteArray): Optional<PasskeyJpaEntity>

    fun findByIdAndAccountId(
        id: Long,
        accountId: Long,
    ): Optional<PasskeyJpaEntity>

    fun findAllByAccountId(accountId: Long): List<PasskeyJpaEntity>

    fun existsByAccountId(accountId: Long): Boolean

    fun deleteAllByAccountId(accountId: Long)
}
