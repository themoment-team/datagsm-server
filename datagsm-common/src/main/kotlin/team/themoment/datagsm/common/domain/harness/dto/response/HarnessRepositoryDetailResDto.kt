package team.themoment.datagsm.common.domain.harness.dto.response

import io.swagger.v3.oas.annotations.media.Schema
import team.themoment.datagsm.ksp.annotation.SdkExport

@SdkExport
data class HarnessRepositoryDetailResDto(
    @field:Schema(description = "레포지토리 소유자", example = "themoment-team")
    val owner: String,
    @field:Schema(description = "레포지토리 이름", example = "datagsm-server")
    val repo: String,
    @field:Schema(description = "owner/repo 형식의 전체 이름", example = "themoment-team/datagsm-server")
    val fullName: String,
    @field:Schema(description = "레포지토리 기본 브랜치. 동기화는 이 브랜치의 .harness/sync.yml을 읽는다", example = "master")
    val defaultBranch: String,
    @field:Schema(description = "기본 브랜치의 .harness/sync.yml 원문. 파일이 없으면 null", nullable = true)
    val configSource: String?,
    @field:Schema(description = "해석한 동기화 설정")
    val config: HarnessSyncConfigResDto,
    @field:Schema(description = "선택할 수 있는 동기화 항목 목록")
    val items: List<HarnessItemResDto>,
    @field:Schema(description = "manifest에 없는 항목이나 버전을 가리켜 반영되지 않는 override ID. 설정 PR을 만들면 정리된다")
    val staleOverrideIds: List<String>,
    @field:Schema(description = "열려 있는 AI 하네스 설정 PR. 없으면 null", nullable = true)
    val openConfigPullRequest: HarnessPullRequestResDto?,
    @field:Schema(description = "최근 동기화 PR 목록 (최대 10개, 최신순)")
    val recentSyncPullRequests: List<HarnessPullRequestResDto>,
    @field:Schema(
        description =
            "이 레포만 대상으로 요청한 가장 최근 동기화(\"지금 동기화\" 등). " +
                "전체 레포의 최근 요청 100건 안에 없거나 실행 기록을 읽지 못했으면 null",
        nullable = true,
    )
    val latestSyncRun: HarnessSyncRunResDto?,
)
