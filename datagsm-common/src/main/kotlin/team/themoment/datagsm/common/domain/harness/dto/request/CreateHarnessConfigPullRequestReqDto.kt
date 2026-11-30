package team.themoment.datagsm.common.domain.harness.dto.request

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.Size

data class CreateHarnessConfigPullRequestReqDto(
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
    @param:Schema(
        description = "PR 대상 브랜치. 생략하면 설정의 base_branch, 그것도 없으면 기본 브랜치. 동기화는 기본 브랜치의 설정을 읽으므로 다른 브랜치로 보내면 기본 브랜치에 반영된 뒤부터 적용된다",
        example = "develop",
        nullable = true,
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
    )
    val baseBranch: String? = null,
)
