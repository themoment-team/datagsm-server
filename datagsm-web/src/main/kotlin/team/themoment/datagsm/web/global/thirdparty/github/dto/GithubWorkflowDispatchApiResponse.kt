package team.themoment.datagsm.web.global.thirdparty.github.dto

import com.fasterxml.jackson.annotation.JsonProperty

/** `return_run_details: true`로 워크플로를 실행했을 때 돌려받는 실행 정보 */
data class GithubWorkflowDispatchApiResponse(
    @field:JsonProperty("workflow_run_id")
    val workflowRunId: Long,
    @field:JsonProperty("html_url")
    val htmlUrl: String,
)
