package team.themoment.datagsm.common.domain.serverstatus.repository

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import team.themoment.datagsm.common.domain.serverstatus.entity.ServerStatusChangeJpaEntity
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerType
import java.time.LocalDateTime

interface ServerStatusChangeJpaRepository : JpaRepository<ServerStatusChangeJpaEntity, Long> {
    fun findTopByServerTypeOrderByChangedAtDescIdDesc(serverType: ServerType): ServerStatusChangeJpaEntity?

    @Query(
        "SELECT c FROM ServerStatusChangeJpaEntity c " +
            "WHERE c.changedAt >= :from AND c.changedAt < :to ORDER BY c.changedAt ASC, c.id ASC",
    )
    fun findAllChangedBetween(
        @Param("from") from: LocalDateTime,
        @Param("to") to: LocalDateTime,
    ): List<ServerStatusChangeJpaEntity>

    @Query(
        "SELECT c FROM ServerStatusChangeJpaEntity c WHERE c.changedAt >= :from ORDER BY c.changedAt ASC, c.id ASC",
    )
    fun findAllChangedSince(
        @Param("from") from: LocalDateTime,
    ): List<ServerStatusChangeJpaEntity>

    @Modifying
    @Query("DELETE FROM ServerStatusChangeJpaEntity c WHERE c.changedAt < :cutoff AND c.id NOT IN :keepIds")
    fun deleteAllChangedBeforeExcept(
        @Param("cutoff") cutoff: LocalDateTime,
        @Param("keepIds") keepIds: Collection<Long>,
    ): Int

    @Modifying
    @Query("DELETE FROM ServerStatusChangeJpaEntity c WHERE c.changedAt < :cutoff")
    fun deleteAllChangedBefore(
        @Param("cutoff") cutoff: LocalDateTime,
    ): Int
}
