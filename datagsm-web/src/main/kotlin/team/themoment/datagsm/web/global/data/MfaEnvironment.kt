package team.themoment.datagsm.web.global.data

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "spring.security.mfa")
data class MfaEnvironment(
    val enabled: Boolean,
)
