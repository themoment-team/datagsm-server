package team.themoment.datagsm.common.domain.student.dto.request

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import team.themoment.datagsm.common.domain.student.entity.constant.StudentEditField
import team.themoment.datagsm.common.domain.student.entity.constant.StudentEditStatus

data class QueryStudentEditRequestReqDto(
    @param:Schema(description = "학생 이름 또는 학번")
    val keyword: String? = null,
    @param:Schema(description = "신청 상태 (미입력 시 대기 중만 조회, ALL은 전체 조회)", defaultValue = "PENDING", nullable = true)
    val requestStatus: StudentEditStatus? = null,
    @param:Schema(description = "변경 항목")
    val field: StudentEditField? = null,
    @field:Min(0)
    @param:Schema(description = "페이지 번호")
    val page: Int = 0,
    @field:Min(1)
    @field:Max(1000)
    @param:Schema(description = "페이지 크기")
    val size: Int = 100,
)
