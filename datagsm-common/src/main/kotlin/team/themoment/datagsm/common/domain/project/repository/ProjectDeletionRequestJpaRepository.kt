package team.themoment.datagsm.common.domain.project.repository

import jakarta.persistence.LockModeType
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import team.themoment.datagsm.common.domain.project.entity.ProjectDeletionRequestJpaEntity
import team.themoment.datagsm.common.domain.project.entity.constant.ProjectRequestStatus

interface ProjectDeletionRequestJpaRepository : JpaRepository<ProjectDeletionRequestJpaEntity, Long> {
    fun existsByPendingProjectId(projectId: Long): Boolean

    @Query("select request.id from ProjectDeletionRequestJpaEntity request where request.pendingProjectId = :projectId")
    fun findPendingRequestId(
        @Param("projectId") projectId: Long,
    ): Long?

    fun findAllByRequestStatus(
        requestStatus: ProjectRequestStatus,
        pageable: Pageable,
    ): Page<ProjectDeletionRequestJpaEntity>

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select request from ProjectDeletionRequestJpaEntity request where request.id = :requestId")
    fun findByIdForUpdate(
        @Param("requestId") requestId: Long,
    ): ProjectDeletionRequestJpaEntity?
}
