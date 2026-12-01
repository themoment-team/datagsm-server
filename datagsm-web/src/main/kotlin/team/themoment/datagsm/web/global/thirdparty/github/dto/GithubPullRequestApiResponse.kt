package team.themoment.datagsm.web.global.thirdparty.github.dto

import com.fasterxml.jackson.annotation.JsonProperty
import java.time.Instant

data class GithubPullRequestApiResponse(
    @field:JsonProperty("number")
    val number: Int,
    @field:JsonProperty("title")
    val title: String,
    // open 또는 closed. 머지된 PR도 closed이며 mergedAt으로 구분한다
    @field:JsonProperty("state")
    val state: String,
    @field:JsonProperty("html_url")
    val htmlUrl: String,
    @field:JsonProperty("head")
    val head: Ref,
    @field:JsonProperty("base")
    val base: Ref,
    @field:JsonProperty("created_at")
    val createdAt: Instant,
    @field:JsonProperty("updated_at")
    val updatedAt: Instant,
    @field:JsonProperty("merged_at")
    val mergedAt: Instant?,
) {
    data class Ref(
        @field:JsonProperty("ref")
        val ref: String,
    )
}
