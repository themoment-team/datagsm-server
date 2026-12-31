package team.themoment.datagsm.common.domain.mfa.dto.response

import io.swagger.v3.oas.annotations.media.Schema
import team.themoment.datagsm.common.domain.mfa.entity.constant.MfaMethod

data class MfaResDto(
    @field:Schema(description = "현재 적용되는 추가 인증 수단. 패스키가 하나라도 있으면 PASSKEY입니다.", example = "PASSKEY")
    val method: MfaMethod,
    @field:Schema(description = "등록된 패스키 목록")
    val passkeys: List<PasskeyResDto>,
)
