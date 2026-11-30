package team.themoment.datagsm.common.domain.harness.dto.request

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.Size

data class PreviewHarnessConfigReqDto(
    @param:Schema(description = "동기화 활성화 여부", example = "true", requiredMode = Schema.RequiredMode.REQUIRED)
    val enabled: Boolean,
    @field:Size(max = 500)
    @param:Schema(
        description = "동기화할 항목 ID 전체 목록. 목록에 없는 항목은 받지 않는다",
        example = "[\"claude/skills/git-commit\"]",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val selectedItemIds: List<String>,
)
