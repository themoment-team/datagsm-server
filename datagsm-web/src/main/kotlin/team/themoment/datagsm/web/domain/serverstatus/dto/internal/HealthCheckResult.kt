package team.themoment.datagsm.web.domain.serverstatus.dto.internal

data class HealthCheckResult(
    val success: Boolean,
    val responseTimeMs: Long,
)
