package team.themoment.datagsm.web.global.thirdparty.github.dto

import com.fasterxml.jackson.annotation.JsonProperty

data class GithubRepositoryApiResponse(
    @field:JsonProperty("id")
    val id: Long,
    @field:JsonProperty("full_name")
    val fullName: String,
    @field:JsonProperty("default_branch")
    val defaultBranch: String,
    @field:JsonProperty("owner")
    val owner: Owner,
) {
    data class Owner(
        @field:JsonProperty("id")
        val id: Long,
        @field:JsonProperty("login")
        val login: String,
    )
}
