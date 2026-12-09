package team.themoment.datagsm.web.global.data

import org.springframework.boot.context.properties.ConfigurationProperties
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerType
import java.time.Duration

@ConfigurationProperties(prefix = "server-status.health-check")
data class ServerHealthCheckEnvironment(
    val timeout: Duration = Duration.ofSeconds(3),
    val urls: Urls,
) {
    data class Urls(
        val web: String,
        val openapi: String,
        val oauthAuthorization: String,
        val oauthUserinfo: String,
    ) {
        fun of(serverType: ServerType): String =
            when (serverType) {
                ServerType.WEB -> web
                ServerType.OPENAPI -> openapi
                ServerType.OAUTH_AUTHORIZATION -> oauthAuthorization
                ServerType.OAUTH_USERINFO -> oauthUserinfo
            }
    }
}
