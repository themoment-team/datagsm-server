package team.themoment.datagsm.web.global.thirdparty.github.dto

import com.fasterxml.jackson.annotation.JsonProperty

data class GithubBranchApiResponse(
    @field:JsonProperty("name")
    val name: String,
)
