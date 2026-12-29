package team.themoment.datagsm.common.domain.mfa.dto.request

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.NotBlank

data class CreateMfaLoginChallengeReqDto(
    @field:NotBlank
    @param:Schema(description = "추가 인증 화면 주소의 token 값", requiredMode = Schema.RequiredMode.REQUIRED)
    val token: String,
)
