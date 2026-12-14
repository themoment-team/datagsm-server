package team.themoment.datagsm.oauth.userinfo.domain.userinfo.service

import org.springframework.dao.DataAccessException
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import team.themoment.datagsm.common.domain.client.repository.ClientUsageRedisRepository
import team.themoment.sdk.logging.logger.logger
import java.time.Clock
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.concurrent.ConcurrentHashMap

@Component
class ClientUsageRecorder(
    private val repository: ClientUsageRedisRepository,
    private val clock: Clock = Clock.systemUTC(),
) {
    private val failedMinutes = ConcurrentHashMap.newKeySet<Instant>()

    fun record(
        clientId: String,
        status: Int,
        peakBasisPoints: Int?,
    ) {
        val completedAt = clock.instant()
        try {
            repository.record(clientId, completedAt, status in 400..599, peakBasisPoints)
        } catch (exception: DataAccessException) {
            if (failedMinutes.add(completedAt.truncatedTo(ChronoUnit.MINUTES))) {
                logger().warn("Failed to record UserInfo usage", exception)
            }
        }
    }

    @Scheduled(fixedDelay = 5_000)
    fun recordCoverage() {
        val now = clock.instant()
        val oldest = now.minus(36, ChronoUnit.DAYS)
        failedMinutes.removeIf { it < oldest }
        try {
            failedMinutes.forEach { minute ->
                repository.recordCoverage(minute, failed = true)
                failedMinutes.remove(minute)
            }
            repository.recordCoverage(clock.instant())
        } catch (exception: DataAccessException) {
            logger().debug("Failed to record UserInfo usage coverage", exception)
        }
    }
}
