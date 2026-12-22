package team.themoment.datagsm.common.domain.harness.dto.request

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size
import team.themoment.datagsm.common.domain.harness.constant.HarnessBranchName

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
    @field:Size(min = 1, max = 255)
    @field:Pattern(regexp = HarnessBranchName.PATTERN, message = HarnessBranchName.INVALID_MESSAGE)
    @param:Schema(
        description = "설정 PR을 보낼 브랜치. 이 브랜치의 .harness/sync.yml과 비교한다. 생략하면 설정의 base_branch, 그것도 없으면 기본 브랜치",
        example = "develop",
        nullable = true,
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
    )
    val baseBranch: String? = null,
    @field:Size(max = 50)
    @param:Schema(
        description =
            "자동으로 받을 그룹. 빈 목록이면 고른 항목만 받는 고정 선택이 된다. " +
                "그룹을 고르면 그 그룹에 새로 추가되는 항목도 자동으로 받으며, 고른 항목이 없어도 그 값을 따른다. " +
                "null이면 기존 값을 유지하되 고른 항목이 없으면 고정 선택이 된다",
        example = "[\"claude\", \"codex\"]",
        nullable = true,
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
    )
    val groups: List<String>? = null,
)
