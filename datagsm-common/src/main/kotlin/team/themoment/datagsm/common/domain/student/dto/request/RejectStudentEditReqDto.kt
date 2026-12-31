package team.themoment.datagsm.common.domain.student.dto.request

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

data class RejectStudentEditReqDto(
    @field:NotBlank
    @field:Size(max = 500)
    @param:Schema(description = "거절 사유", maxLength = 500)
    val reason: String,
)
