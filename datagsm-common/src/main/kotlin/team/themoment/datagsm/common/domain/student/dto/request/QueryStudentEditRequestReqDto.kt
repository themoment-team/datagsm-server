package team.themoment.datagsm.common.domain.student.dto.request

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.Pattern
import team.themoment.datagsm.common.domain.student.entity.constant.StudentEditField

data class QueryStudentEditRequestReqDto(
    @param:Schema(description = "학생 이름 또는 학번")
    val keyword: String? = null,
    @field:Pattern(regexp = "PENDING|ACCEPTED|REJECTED|ALL")
    @param:Schema(description = "신청 상태", allowableValues = ["PENDING", "ACCEPTED", "REJECTED", "ALL"])
    val requestStatus: String = "PENDING",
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
