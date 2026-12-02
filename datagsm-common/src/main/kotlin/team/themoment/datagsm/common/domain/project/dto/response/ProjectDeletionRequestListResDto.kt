package team.themoment.datagsm.common.domain.project.dto.response

import io.swagger.v3.oas.annotations.media.Schema
import team.themoment.datagsm.ksp.annotation.SdkExport

@SdkExport
data class ProjectDeletionRequestListResDto(
    @field:Schema(description = "전체 페이지 수")
    val totalPages: Int,
    @field:Schema(description = "전체 신청 수")
    val totalElements: Long,
    @field:Schema(description = "프로젝트 삭제 신청 목록")
    val requests: List<ProjectDeletionRequestResDto>,
)
