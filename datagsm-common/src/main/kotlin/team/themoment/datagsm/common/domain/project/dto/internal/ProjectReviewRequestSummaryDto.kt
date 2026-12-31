package team.themoment.datagsm.common.domain.project.dto.internal

import team.themoment.datagsm.common.domain.project.entity.constant.ProjectRequestStatus
import team.themoment.datagsm.common.domain.project.entity.constant.ProjectReviewRequestType
import team.themoment.datagsm.common.domain.student.dto.internal.ParticipantInfoDto
import java.time.LocalDateTime

data class ProjectReviewRequestSummaryDto(
    val id: Long,
    val type: ProjectReviewRequestType,
    val projectName: String,
    val iconKey: String?,
    val requestedBy: ParticipantInfoDto?,
    val requestedAt: LocalDateTime,
    val requestStatus: ProjectRequestStatus,
)
