package team.themoment.datagsm.web.global.thirdparty.github.dto

import com.fasterxml.jackson.annotation.JsonProperty
import java.time.Instant

data class GithubWorkflowRunListApiResponse(
    @field:JsonProperty("workflow_runs")
    val workflowRuns: List<GithubWorkflowRunApiResponse>,
)

data class GithubWorkflowRunApiResponse(
    @field:JsonProperty("id")
    val id: Long,
    // 워크플로의 run-name. 동기화 워크플로는 대상 레포를 지정하면 "Sync AI Harness files · owner/repo"가 된다
    @field:JsonProperty("display_title")
    val displayTitle: String,
    // queued, in_progress, completed 등. completed일 때만 conclusion이 정해진다
    @field:JsonProperty("status")
    val status: String,
    @field:JsonProperty("conclusion")
    val conclusion: String?,
    @field:JsonProperty("html_url")
    val htmlUrl: String,
    @field:JsonProperty("created_at")
    val createdAt: Instant,
)
