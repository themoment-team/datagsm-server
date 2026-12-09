package team.themoment.datagsm.common.domain.serverstatus.entity.constant

enum class ServerType(
    val applicationName: String,
    val displayName: String,
) {
    WEB("datagsm-web", "Web"),
    OPENAPI("datagsm-openapi", "OpenAPI"),
    OAUTH_AUTHORIZATION("datagsm-oauth-authorization", "OAuth Authorization"),
    OAUTH_USERINFO("datagsm-oauth-userinfo", "OAuth Resource"),
    ;

    companion object {
        fun fromApplicationName(applicationName: String): ServerType? = entries.find { it.applicationName == applicationName }
    }
}
