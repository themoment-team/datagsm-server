package team.themoment.datagsm.common.domain.harness.dto.response

import io.swagger.v3.oas.annotations.media.Schema
import team.themoment.datagsm.ksp.annotation.SdkExport

@SdkExport
data class HarnessConfigPreviewResDto(
    @field:Schema(description = "선택에 맞게 만든 .harness/sync.yml 내용")
    val content: String,
    @field:Schema(description = "비교 기준인 대상 브랜치의 현재 .harness/sync.yml 원문. 파일이 없으면 null", nullable = true)
    val currentContent: String?,
    @field:Schema(description = "대상 브랜치의 현재 설정과 달라지는지 여부. false면 설정 PR을 만들 수 없다", example = "true")
    val changed: Boolean,
    @field:Schema(description = "새로 받게 되는 항목 ID", example = "[\"claude/hooks/logging\"]")
    val addedItemIds: List<String>,
    @field:Schema(description = "더 이상 받지 않는 항목 ID", example = "[\"claude/skills/test\"]")
    val removedItemIds: List<String>,
    @field:Schema(description = "정리되는 override ID", example = "[]")
    val removedStaleOverrideIds: List<String>,
)
