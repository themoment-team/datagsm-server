package team.themoment.datagsm.common.domain.mfa.dto.response

import io.swagger.v3.oas.annotations.media.Schema

data class MfaLoginResDto(
    @field:Schema(description = "브라우저가 최상위 이동으로 열어야 할 IdP 세션 확립 주소. 짧은 시간 동안 한 번만 쓸 수 있습니다.")
    val redirectUrl: String,
)
