package team.themoment.datagsm.common.domain.serverstatus.repository

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import team.themoment.datagsm.common.domain.serverstatus.entity.ServerLifecycleEventJpaEntity
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerLifecycleEventType
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerType
import java.time.LocalDateTime

interface ServerLifecycleEventJpaRepository : JpaRepository<ServerLifecycleEventJpaEntity, Long> {
    fun findTopByServerTypeOrderByOccurredAtDescIdDesc(serverType: ServerType): ServerLifecycleEventJpaEntity?

    fun findTopByServerTypeAndOccurredAtLessThanEqualOrderByOccurredAtDescIdDesc(
        serverType: ServerType,
        occurredAt: LocalDateTime,
    ): ServerLifecycleEventJpaEntity?

    fun findTopByServerTypeAndOccurredAtBeforeOrderByOccurredAtDescIdDesc(
        serverType: ServerType,
        occurredAt: LocalDateTime,
    ): ServerLifecycleEventJpaEntity?

    fun existsByServerTypeAndEventTypeAndOccurredAtBetween(
        serverType: ServerType,
        eventType: ServerLifecycleEventType,
        from: LocalDateTime,
        to: LocalDateTime,
    ): Boolean

    @Query(
        "SELECT e FROM ServerLifecycleEventJpaEntity e " +
            "WHERE e.occurredAt >= :from AND e.occurredAt < :to ORDER BY e.occurredAt ASC, e.id ASC",
    )
    fun findAllOccurredBetween(
        @Param("from") from: LocalDateTime,
        @Param("to") to: LocalDateTime,
    ): List<ServerLifecycleEventJpaEntity>

    @Modifying
    @Query("DELETE FROM ServerLifecycleEventJpaEntity e WHERE e.occurredAt < :cutoff AND e.id NOT IN :keepIds")
    fun deleteAllOccurredBeforeExcept(
        @Param("cutoff") cutoff: LocalDateTime,
        @Param("keepIds") keepIds: Collection<Long>,
    ): Int

    @Modifying
    @Query("DELETE FROM ServerLifecycleEventJpaEntity e WHERE e.occurredAt < :cutoff")
    fun deleteAllOccurredBefore(
        @Param("cutoff") cutoff: LocalDateTime,
    ): Int
}
