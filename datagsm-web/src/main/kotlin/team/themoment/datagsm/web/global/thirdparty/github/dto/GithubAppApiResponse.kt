package team.themoment.datagsm.web.global.thirdparty.github.dto

import com.fasterxml.jackson.annotation.JsonProperty

data class GithubAppApiResponse(
    @field:JsonProperty("slug")
    val slug: String,
)
