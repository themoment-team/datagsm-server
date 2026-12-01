package team.themoment.datagsm.web.global.thirdparty.github.dto

import com.fasterxml.jackson.annotation.JsonProperty
import java.time.Instant

data class GithubInstallationTokenApiResponse(
    @field:JsonProperty("token")
    val token: String,
    @field:JsonProperty("expires_at")
    val expiresAt: Instant,
)
