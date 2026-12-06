package team.themoment.datagsm.common.domain.serverstatus.repository

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import team.themoment.datagsm.common.domain.serverstatus.entity.ServerStatusHourlyJpaEntity
import java.time.LocalDateTime

interface ServerStatusHourlyJpaRepository : JpaRepository<ServerStatusHourlyJpaEntity, Long> {
    @Query(
        "SELECT h FROM ServerStatusHourlyJpaEntity h WHERE h.hourStart >= :from AND h.hourStart < :to",
    )
    fun findAllHourStartBetween(
        @Param("from") from: LocalDateTime,
        @Param("to") to: LocalDateTime,
    ): List<ServerStatusHourlyJpaEntity>

    @Modifying
    @Query("DELETE FROM ServerStatusHourlyJpaEntity h WHERE h.hourStart < :cutoff")
    fun deleteAllHourStartBefore(
        @Param("cutoff") cutoff: LocalDateTime,
    ): Int
}
