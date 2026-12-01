package team.themoment.datagsm.web.global.thirdparty.github.dto

import com.fasterxml.jackson.annotation.JsonProperty

data class GithubInstallationApiResponse(
    @field:JsonProperty("id")
    val id: Long,
)
