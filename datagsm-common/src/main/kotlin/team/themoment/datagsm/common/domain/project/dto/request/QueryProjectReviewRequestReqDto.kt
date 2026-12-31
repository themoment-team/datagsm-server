package team.themoment.datagsm.common.domain.project.dto.request

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.Size
import team.themoment.datagsm.common.domain.project.entity.constant.ProjectRequestStatus
import team.themoment.datagsm.common.domain.project.entity.constant.ProjectReviewRequestType

data class QueryProjectReviewRequestReqDto(
    @param:Schema(
        description = "신청 상태 (미입력 시 대기 중만 조회)",
        defaultValue = "PENDING",
        nullable = true,
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
    )
    val requestStatus: ProjectRequestStatus? = ProjectRequestStatus.PENDING,
    @param:Schema(
        description = "신청 종류 (미입력 시 전체 조회)",
        nullable = true,
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
    )
    val type: ProjectReviewRequestType? = null,
    @field:Size(max = 100)
    @param:Schema(
        description = "신청에 적힌 프로젝트 이름 (부분 일치)",
        example = "DataGSM",
        maxLength = 100,
        nullable = true,
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
    )
    val projectName: String? = null,
    @field:Min(0)
    @param:Schema(
        description = "페이지 번호",
        defaultValue = "0",
        minimum = "0",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
    )
    val page: Int = 0,
    @field:Min(1)
    @field:Max(1000)
    @param:Schema(
        description = "페이지 크기",
        defaultValue = "100",
        minimum = "1",
        maximum = "1000",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
    )
    val size: Int = 100,
)
