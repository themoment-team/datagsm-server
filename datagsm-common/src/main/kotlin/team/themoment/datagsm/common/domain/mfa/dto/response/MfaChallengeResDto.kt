package team.themoment.datagsm.common.domain.mfa.dto.response

import io.swagger.v3.oas.annotations.media.Schema
import team.themoment.datagsm.common.domain.mfa.entity.constant.MfaMethod

data class MfaChallengeResDto(
    @field:Schema(description = "추가 인증 요청 식별자. 5분간 유효합니다.")
    val challengeId: String,
    @field:Schema(description = "인증 수단", example = "EMAIL")
    val method: MfaMethod,
    @field:Schema(description = "navigator.credentials에 전달할 publicKey 옵션의 JSON 표현. method가 EMAIL이면 null입니다.", type = "object")
    val publicKey: Map<String, Any?>?,
)
