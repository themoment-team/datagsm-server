package team.themoment.datagsm.web.global.usage

import org.springframework.dao.DataAccessException
import org.springframework.http.HttpStatus
import team.themoment.datagsm.common.domain.client.dto.response.ClientUsagePointResDto
import team.themoment.datagsm.common.domain.client.repository.ClientUsageRedisRepository
import team.themoment.datagsm.common.domain.client.repository.UsageScope
import team.themoment.sdk.exception.ExpectedException
import team.themoment.sdk.logging.logger.logger
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit

enum class UsagePeriod(
    val parameter: String,
    val bucketSize: String,
    val interval: Duration,
    val count: Int,
) {
    HOURS_24("24h", "1h", Duration.ofHours(1), 24),
    DAYS_7("7d", "1d", Duration.ofDays(1), 7),
    DAYS_30("30d", "1d", Duration.ofDays(1), 30),
    ;

    fun read(
        repository: ClientUsageRedisRepository,
        id: String,
        clock: Clock,
        scope: UsageScope,
    ): UsageSummary {
        val to = clock.instant().minusSeconds(10).truncatedTo(ChronoUnit.MINUTES)
        val from = to.minus(interval.multipliedBy(count.toLong()))
        val buckets =
            try {
                repository.read(id, from, interval, count, scope)
            } catch (exception: DataAccessException) {
                logger().warn("Failed to query usage", exception)
                throw ExpectedException("사용량을 조회할 수 없습니다.", HttpStatus.SERVICE_UNAVAILABLE)
            }
        val totalRequests = buckets.sumOf { it.totalRequests }
        val errorRequests = buckets.sumOf { it.errorRequests }
        return UsageSummary(
            period = parameter,
            bucketSize = bucketSize,
            from = from,
            to = to,
            totalRequests = totalRequests,
            errorRequests = errorRequests,
            peakUsagePercent = buckets.mapNotNull { it.peakBasisPoints }.maxOrNull()?.div(100.0),
            errorRatePercent = if (totalRequests == 0L) 0.0 else errorRequests.toDouble() / totalRequests * 100,
            hasFullCoverage = buckets.all { it.hasFullCoverage },
            series =
                buckets.mapIndexed { index, bucket ->
                    val start = from.plus(interval.multipliedBy(index.toLong()))
                    ClientUsagePointResDto(start, start.plus(interval), bucket.totalRequests, bucket.hasFullCoverage)
                },
        )
    }

    companion object {
        fun parse(period: String): UsagePeriod =
            entries.firstOrNull { it.parameter == period }
                ?: throw ExpectedException("지원하지 않는 조회 기간입니다.", HttpStatus.BAD_REQUEST)
    }
}

data class UsageSummary(
    val period: String,
    val bucketSize: String,
    val from: Instant,
    val to: Instant,
    val totalRequests: Long,
    val errorRequests: Long,
    val peakUsagePercent: Double?,
    val errorRatePercent: Double,
    val hasFullCoverage: Boolean,
    val series: List<ClientUsagePointResDto>,
)
