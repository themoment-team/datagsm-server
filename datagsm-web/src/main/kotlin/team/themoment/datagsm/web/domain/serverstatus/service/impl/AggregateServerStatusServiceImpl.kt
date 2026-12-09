package team.themoment.datagsm.web.domain.serverstatus.service.impl

import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import team.themoment.datagsm.common.domain.serverstatus.entity.ServerStatusHourlyJpaEntity
import team.themoment.datagsm.common.domain.serverstatus.repository.ServerStatusHourlyJpaRepository
import team.themoment.datagsm.web.domain.serverstatus.service.AggregateServerStatusService
import team.themoment.datagsm.web.domain.serverstatus.support.HourlyServerStatusAggregator
import team.themoment.sdk.logging.logger.logger
import java.time.Clock
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

@Service
class AggregateServerStatusServiceImpl(
    private val hourlyServerStatusAggregator: HourlyServerStatusAggregator,
    private val serverStatusHourlyJpaRepository: ServerStatusHourlyJpaRepository,
    private val clock: Clock = Clock.systemDefaultZone(),
) : AggregateServerStatusService {
    // 스케줄러가 한 번 건너뛰어도 다음 실행에서 채워지도록 지난 24시간을 매번 다시 집계한다.
    @Transactional
    override fun execute() {
        val now = LocalDateTime.now(clock)
        val to = now.truncatedTo(ChronoUnit.HOURS)
        val from = to.minusHours(REAGGREGATION_HOURS)

        val results = hourlyServerStatusAggregator.aggregate(from, to, now)
        val existing =
            serverStatusHourlyJpaRepository
                .findAllHourStartBetween(from, to)
                .associateBy { it.serverType to it.hourStart }

        val entities =
            results.map { result ->
                val entity =
                    existing[result.serverType to result.hourStart]
                        ?: ServerStatusHourlyJpaEntity().apply {
                            serverType = result.serverType
                            hourStart = result.hourStart
                        }
                entity.apply {
                    status = result.status
                    totalCount = result.totalCount
                    successCount = result.successCount
                    avgResponseTimeMs = result.avgResponseTimeMs
                }
            }
        serverStatusHourlyJpaRepository.saveAll(entities)
        logger().info("Aggregated {} hourly server statuses from {} to {}", entities.size, from, to)
    }

    companion object {
        private const val REAGGREGATION_HOURS = 24L
    }
}
