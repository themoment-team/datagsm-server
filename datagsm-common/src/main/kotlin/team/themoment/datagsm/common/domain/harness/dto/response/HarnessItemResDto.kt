package team.themoment.datagsm.common.domain.harness.dto.response

import io.swagger.v3.oas.annotations.media.Schema
import team.themoment.datagsm.common.domain.harness.constant.HarnessDomain
import team.themoment.datagsm.ksp.annotation.SdkExport

@SdkExport
data class HarnessItemResDto(
    @field:Schema(description = "동기화 항목 ID", example = "claude/skills/git-commit")
    val id: String,
    @field:Schema(description = "분류. 훅·설정 항목은 null", example = "COMMON", nullable = true)
    val domain: HarnessDomain?,
    @field:Schema(description = "항목이 속한 그룹. 비어 있으면 직접 선택해야만 받는다", example = "[\"claude\"]")
    val groups: List<String>,
    @field:Schema(description = "현재 설정으로 동기화되는지 여부", example = "true")
    val selected: Boolean,
    @field:Schema(description = "고정된 버전. 최신 버전을 받으면 null", example = "v1", nullable = true)
    val pinnedVersion: String?,
    @field:Schema(description = "고정할 수 있는 이전 버전 목록", example = "[\"v1\"]")
    val availableVersions: List<String>,
)
