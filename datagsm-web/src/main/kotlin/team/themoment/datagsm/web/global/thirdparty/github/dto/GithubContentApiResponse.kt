package team.themoment.datagsm.web.global.thirdparty.github.dto

import com.fasterxml.jackson.annotation.JsonProperty

data class GithubContentApiResponse(
    @field:JsonProperty("sha")
    val sha: String,
)
