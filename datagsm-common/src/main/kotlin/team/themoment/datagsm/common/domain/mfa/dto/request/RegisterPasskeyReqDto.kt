package team.themoment.datagsm.common.domain.mfa.dto.request

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

data class RegisterPasskeyReqDto(
    @field:NotBlank
    @param:Schema(description = "패스키 등록 옵션 발급 시 받은 식별자", requiredMode = Schema.RequiredMode.REQUIRED)
    val challengeId: String,
    @field:NotBlank
    @field:Size(max = 50)
    @param:Schema(
        description = "사용자가 구분할 수 있는 패스키 이름",
        example = "내 맥북",
        maxLength = 50,
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val label: String,
    @param:Schema(
        description = "navigator.credentials.create() 결과의 JSON 표현",
        type = "object",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val credential: Map<String, Any?>,
)
