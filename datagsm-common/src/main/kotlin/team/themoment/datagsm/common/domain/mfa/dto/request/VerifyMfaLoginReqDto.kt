package team.themoment.datagsm.common.domain.mfa.dto.request

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.NotBlank

data class VerifyMfaLoginReqDto(
    @field:NotBlank
    @param:Schema(description = "추가 인증 화면 주소의 token 값", requiredMode = Schema.RequiredMode.REQUIRED)
    val token: String,
    @field:NotBlank
    @param:Schema(description = "추가 인증 요청 시 받은 식별자", requiredMode = Schema.RequiredMode.REQUIRED)
    val challengeId: String,
    @param:Schema(description = "이메일로 받은 인증 코드. method가 EMAIL일 때 필수입니다.", example = "12345678")
    val code: String? = null,
    @param:Schema(description = "navigator.credentials.get() 결과의 JSON 표현. method가 PASSKEY일 때 필수입니다.", type = "object")
    val credential: Map<String, Any?>? = null,
    @param:Schema(description = "이 기기에서 30일간 로그인 추가 인증을 생략할지 여부", example = "false", defaultValue = "false")
    val trustDevice: Boolean = false,
)
