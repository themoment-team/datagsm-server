package team.themoment.datagsm.oauth.authorization.global.data

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "spring.security.mfa")
data class MfaEnvironment(
    val enabled: Boolean,
    val rpId: String,
    val allowedOrigins: Set<String>,
    val allowedClientIds: Set<String>,
)
