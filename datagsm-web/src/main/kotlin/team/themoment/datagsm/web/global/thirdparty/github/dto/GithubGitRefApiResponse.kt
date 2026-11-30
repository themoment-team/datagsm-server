package team.themoment.datagsm.web.global.thirdparty.github.dto

import com.fasterxml.jackson.annotation.JsonProperty

data class GithubGitRefApiResponse(
    @field:JsonProperty("object")
    val target: Target,
) {
    data class Target(
        @field:JsonProperty("sha")
        val sha: String,
    )
}
