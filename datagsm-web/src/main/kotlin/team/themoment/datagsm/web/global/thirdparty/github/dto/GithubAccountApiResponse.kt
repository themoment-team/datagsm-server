package team.themoment.datagsm.web.global.thirdparty.github.dto

import com.fasterxml.jackson.annotation.JsonProperty

data class GithubAccountApiResponse(
    @field:JsonProperty("id")
    val id: Long,
    @field:JsonProperty("login")
    val login: String,
)
