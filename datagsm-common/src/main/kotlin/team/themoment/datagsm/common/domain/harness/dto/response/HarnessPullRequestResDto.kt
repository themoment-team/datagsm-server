package team.themoment.datagsm.common.domain.harness.dto.response

import io.swagger.v3.oas.annotations.media.Schema
import team.themoment.datagsm.common.domain.harness.constant.HarnessPullRequestState
import team.themoment.datagsm.ksp.annotation.SdkExport
import java.time.Instant

@SdkExport
data class HarnessPullRequestResDto(
    @field:Schema(description = "PR 번호", example = "12")
    val number: Int,
    @field:Schema(description = "PR 제목", example = "[global] AI 하네스 동기화 설정 변경")
    val title: String,
    @field:Schema(description = "PR 주소", example = "https://github.com/themoment-team/datagsm-server/pull/12")
    val url: String,
    @field:Schema(description = "PR 상태", example = "OPEN")
    val state: HarnessPullRequestState,
    @field:Schema(description = "PR 브랜치", example = "harness-sync/develop")
    val headBranch: String,
    @field:Schema(description = "PR 대상 브랜치", example = "develop")
    val baseBranch: String,
    @field:Schema(description = "생성 시각")
    val createdAt: Instant,
    @field:Schema(description = "마지막 갱신 시각")
    val updatedAt: Instant,
    @field:Schema(description = "머지 시각. 머지되지 않았으면 null", nullable = true)
    val mergedAt: Instant?,
)
