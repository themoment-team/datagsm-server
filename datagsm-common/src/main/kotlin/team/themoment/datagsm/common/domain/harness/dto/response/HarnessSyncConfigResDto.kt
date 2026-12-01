package team.themoment.datagsm.common.domain.harness.dto.response

import io.swagger.v3.oas.annotations.media.Schema
import team.themoment.datagsm.ksp.annotation.SdkExport

@SdkExport
data class HarnessSyncConfigResDto(
    @field:Schema(description = "동기화 활성화 여부", example = "true")
    val enabled: Boolean,
    @field:Schema(description = "자동으로 받는 그룹. 설정하지 않았으면 하네스 기본 그룹", example = "[\"claude\", \"codex\"]")
    val groups: List<String>,
    @field:Schema(description = "groups를 설정하지 않아 하네스 기본 그룹을 따르는지 여부", example = "true")
    val usesDefaultGroups: Boolean,
    @field:Schema(description = "sync PR 대상 브랜치. null이면 레포지토리 기본 브랜치", example = "develop", nullable = true)
    val baseBranch: String?,
    @field:Schema(description = "sync PR 브랜치 접두사. null이면 harness-sync/", example = "harness-sync/", nullable = true)
    val branchPrefix: String?,
    @field:Schema(description = "sync PR 언어(en, ko). null이면 en", example = "ko", nullable = true)
    val language: String?,
    @field:Schema(description = "sync PR에 라벨을 붙일지 여부. null이면 붙인다", example = "true", nullable = true)
    val prLabel: Boolean?,
)
