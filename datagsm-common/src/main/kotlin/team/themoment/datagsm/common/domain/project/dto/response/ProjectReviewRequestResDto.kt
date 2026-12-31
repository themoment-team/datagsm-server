package team.themoment.datagsm.common.domain.project.dto.response

import io.swagger.v3.oas.annotations.media.Schema
import team.themoment.datagsm.common.domain.project.entity.constant.ProjectRequestStatus
import team.themoment.datagsm.common.domain.project.entity.constant.ProjectReviewRequestType
import team.themoment.datagsm.common.domain.student.dto.internal.ParticipantInfoDto
import team.themoment.datagsm.ksp.annotation.SdkExport
import java.time.LocalDateTime

@SdkExport
data class ProjectReviewRequestResDto(
    @field:Schema(description = "신청 ID (삭제 신청과 신규·수정 신청의 ID는 서로 겹칠 수 있어 type과 함께 구분한다)", example = "1")
    val id: Long,
    @field:Schema(description = "신청 종류 (CREATION: 신규, MODIFICATION: 수정, DELETION: 삭제)", example = "CREATION")
    val type: ProjectReviewRequestType,
    @field:Schema(description = "신청에 적힌 프로젝트 이름", example = "DataGSM 프로젝트")
    val projectName: String,
    @field:Schema(
        description = "프로젝트 아이콘 URL (삭제 신청은 현재 프로젝트의 아이콘이며, 프로젝트가 삭제되었으면 null)",
        example = "https://cdn.datagsm.kr/project-icons/uuid.png",
        nullable = true,
    )
    val iconUrl: String?,
    @field:Schema(description = "신청자 정보 (학생 정보가 삭제되었으면 null)", nullable = true)
    val requestedBy: ParticipantInfoDto?,
    @field:Schema(description = "신청 일시")
    val requestedAt: LocalDateTime,
    @field:Schema(description = "신청 상태")
    val requestStatus: ProjectRequestStatus,
)
