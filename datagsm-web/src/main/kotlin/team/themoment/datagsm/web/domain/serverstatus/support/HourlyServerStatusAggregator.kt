package team.themoment.datagsm.web.domain.serverstatus.support

import org.springframework.stereotype.Component
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerType
import team.themoment.datagsm.common.domain.serverstatus.repository.ServerHealthCheckJpaRepository
import team.themoment.datagsm.common.domain.serverstatus.repository.ServerLifecycleEventJpaRepository
import team.themoment.datagsm.web.domain.serverstatus.dto.internal.HourlyServerStatus
import java.time.LocalDateTime

@Component
class HourlyServerStatusAggregator(
    private val serverHealthCheckJpaRepository: ServerHealthCheckJpaRepository,
    private val serverLifecycleEventJpaRepository: ServerLifecycleEventJpaRepository,
) {
    fun aggregate(
        from: LocalDateTime,
        to: LocalDateTime,
        now: LocalDateTime,
    ): List<HourlyServerStatus> {
        val checks = serverHealthCheckJpaRepository.findAllCheckedBetween(from, to)
        val eventsBeforeRange =
            ServerType.entries.mapNotNull {
                serverLifecycleEventJpaRepository.findTopByServerTypeAndOccurredAtBeforeOrderByOccurredAtDescIdDesc(it, from)
            }
        val eventsInRange = serverLifecycleEventJpaRepository.findAllOccurredBetween(from, to)
        return HourlyServerStatusCalculator.calculate(from, to, now, checks, eventsBeforeRange + eventsInRange)
    }
}
