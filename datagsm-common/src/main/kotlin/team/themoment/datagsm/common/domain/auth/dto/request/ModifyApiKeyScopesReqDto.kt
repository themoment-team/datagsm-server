package team.themoment.datagsm.common.domain.auth.dto.request

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.NotEmpty

data class ModifyApiKeyScopesReqDto(
    @field:NotEmpty(message = "scope는 최소 1개 이상 선택해야 합니다.")
    @param:Schema(
        description = "API 키 권한 범위 목록 (최소 1개, 키를 발급한 계정이 USER면 읽기 범위만 허용)",
        requiredMode = Schema.RequiredMode.REQUIRED,
        example = "[\"student:read\", \"club:read\"]",
    )
    val scopes: Set<String>,
)
