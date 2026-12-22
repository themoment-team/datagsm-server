package team.themoment.datagsm.common.domain.serverstatus.repository

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import team.themoment.datagsm.common.domain.serverstatus.entity.ServerHealthCheckJpaEntity
import java.time.LocalDateTime

interface ServerHealthCheckJpaRepository : JpaRepository<ServerHealthCheckJpaEntity, Long> {
    @Query(
        "SELECT c FROM ServerHealthCheckJpaEntity c WHERE c.checkedAt >= :from AND c.checkedAt < :to",
    )
    fun findAllCheckedBetween(
        @Param("from") from: LocalDateTime,
        @Param("to") to: LocalDateTime,
    ): List<ServerHealthCheckJpaEntity>

    @Modifying
    @Query("DELETE FROM ServerHealthCheckJpaEntity c WHERE c.checkedAt < :cutoff")
    fun deleteAllCheckedBefore(
        @Param("cutoff") cutoff: LocalDateTime,
    ): Int
}
