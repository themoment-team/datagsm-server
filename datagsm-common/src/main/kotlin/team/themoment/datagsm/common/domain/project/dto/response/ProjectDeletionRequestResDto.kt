package team.themoment.datagsm.common.domain.project.dto.response

import io.swagger.v3.oas.annotations.media.Schema
import team.themoment.datagsm.common.domain.project.entity.constant.ProjectRequestStatus
import team.themoment.datagsm.common.domain.student.dto.internal.ParticipantInfoDto
import team.themoment.datagsm.ksp.annotation.SdkExport
import java.time.LocalDateTime

@SdkExport
data class ProjectDeletionRequestResDto(
    @field:Schema(description = "삭제 신청 ID")
    val id: Long,
    @field:Schema(description = "신청 대상 프로젝트 ID")
    val projectId: Long,
    @field:Schema(description = "신청 당시 프로젝트 이름")
    val projectName: String,
    @field:Schema(description = "신청한 학생 ID")
    val requestedById: Long,
    @field:Schema(description = "신청자 정보 (학생 정보가 삭제되었으면 null)", nullable = true)
    val requestedBy: ParticipantInfoDto?,
    @field:Schema(description = "삭제 신청 상태")
    val requestStatus: ProjectRequestStatus,
    @field:Schema(description = "신청 시각")
    val requestedAt: LocalDateTime,
    @field:Schema(description = "처리 시각")
    val processedAt: LocalDateTime?,
    @field:Schema(description = "거절 사유")
    val rejectReason: String?,
)
