package team.themoment.datagsm.common.domain.project.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Index
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import org.hibernate.annotations.DynamicUpdate
import team.themoment.datagsm.common.domain.project.entity.constant.ProjectRequestStatus
import java.time.LocalDateTime

@Entity
@DynamicUpdate
@Table(
    name = "tb_project_deletion_request",
    indexes = [Index(name = "idx_project_deletion_request_status", columnList = "request_status")],
    uniqueConstraints = [UniqueConstraint(name = "uq_project_deletion_request_pending", columnNames = ["pending_project_id"])],
)
class ProjectDeletionRequestJpaEntity(
    // 프로젝트가 삭제된 뒤에도 심사 이력을 조회할 수 있도록 신청 시점의 값을 저장한다.
    @field:Column(name = "project_id", nullable = false)
    val projectId: Long,
    @field:Column(name = "project_name", nullable = false, length = 100)
    val projectName: String,
    @field:Column(name = "requested_by_id", nullable = false)
    val requestedById: Long,
) {
    @field:Id
    @field:GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
        private set

    @field:Column(name = "pending_project_id")
    var pendingProjectId: Long? = projectId
        private set

    @field:Enumerated(EnumType.STRING)
    @field:Column(name = "request_status", nullable = false)
    var requestStatus: ProjectRequestStatus = ProjectRequestStatus.PENDING
        private set

    @field:Column(name = "requested_at", nullable = false)
    val requestedAt: LocalDateTime = LocalDateTime.now()

    @field:Column(name = "processed_at")
    var processedAt: LocalDateTime? = null
        private set

    @field:Column(name = "reject_reason", length = 500)
    var rejectReason: String? = null
        private set

    fun accept() {
        complete(ProjectRequestStatus.ACCEPTED)
    }

    fun reject(reason: String) {
        rejectReason = reason
        complete(ProjectRequestStatus.REJECTED)
    }

    private fun complete(status: ProjectRequestStatus) {
        requestStatus = status
        processedAt = LocalDateTime.now()
        pendingProjectId = null
    }
}
