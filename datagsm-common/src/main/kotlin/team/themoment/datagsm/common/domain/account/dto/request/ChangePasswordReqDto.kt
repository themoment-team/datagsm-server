package team.themoment.datagsm.common.domain.account.dto.request

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.Email
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

data class ChangePasswordReqDto(
    @field:NotBlank
    @field:Email
    @field:Size(max = 50)
    @param:Schema(
        description = "비밀번호를 재설정할 계정 이메일",
        example = "user@gsm.hs.kr",
        maxLength = 50,
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val email: String,
    @field:NotBlank
    @param:Schema(description = "이메일로 받은 비밀번호 재설정 인증 코드", example = "12345678", requiredMode = Schema.RequiredMode.REQUIRED)
    val code: String,
    @field:NotBlank
    @field:Size(min = 8, max = 100)
    @param:Schema(
        description = "새 비밀번호 (기존 비밀번호와 달라야 함)",
        example = "newPassword123!",
        minLength = 8,
        maxLength = 100,
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val newPassword: String,
    @param:Schema(description = "비밀번호 재설정용 패스키 인증을 요청하고 받은 식별자. 패스키가 등록된 계정은 필수입니다.")
    val challengeId: String? = null,
    @param:Schema(
        description = "navigator.credentials.get() 결과의 JSON 표현. 패스키가 등록된 계정은 필수입니다.",
        type = "object",
    )
    val credential: Map<String, Any?>? = null,
)
