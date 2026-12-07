package team.themoment.datagsm.web.domain.serverstatus.support

import team.themoment.datagsm.common.domain.serverstatus.entity.ServerHealthCheckJpaEntity
import team.themoment.datagsm.common.domain.serverstatus.entity.ServerLifecycleEventJpaEntity
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerLifecycleEventType
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerPlannedDowntime
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerStatus
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerType
import team.themoment.datagsm.web.domain.serverstatus.dto.internal.HourlyServerStatus
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import kotlin.math.roundToLong

/**
 * 1분 단위 확인 기록과 시작·종료 기록으로 서버별 시간 단위 상태를 계산한다.
 * 확인 기록도 시작·종료 기록도 없는 시간은 결과에서 빠지고, 조회할 때 기록 없음으로 채운다.
 */
object HourlyServerStatusCalculator {
    /**
     * @param lifecycleEvents [from] 이전의 서버별 마지막 기록을 포함해야 구간 시작 시점에 배포 중이었는지 알 수 있다.
     */
    fun calculate(
        from: LocalDateTime,
        to: LocalDateTime,
        now: LocalDateTime,
        checks: List<ServerHealthCheckJpaEntity>,
        lifecycleEvents: List<ServerLifecycleEventJpaEntity>,
    ): List<HourlyServerStatus> {
        val hourStarts = generateSequence(from.truncatedTo(ChronoUnit.HOURS)) { it.plusHours(1) }.takeWhile { it.isBefore(to) }.toList()
        val checksByServer = checks.groupBy { it.serverType }
        val eventsByServer = lifecycleEvents.groupBy { it.serverType }

        return ServerType.entries.flatMap { serverType ->
            val checksByHour = checksByServer[serverType].orEmpty().groupBy { it.checkedAt.truncatedTo(ChronoUnit.HOURS) }
            val serverEvents = eventsByServer[serverType].orEmpty().sortedWith(compareBy({ it.occurredAt }, { it.id }))
            val deployPeriods = deployPeriodsOf(serverEvents, now)

            hourStarts.mapNotNull { hourStart ->
                calculateHour(
                    serverType = serverType,
                    hourStart = hourStart,
                    hourChecks = checksByHour[hourStart].orEmpty(),
                    serverEvents = serverEvents,
                    deployPeriods = deployPeriods,
                )
            }
        }
    }

    private fun calculateHour(
        serverType: ServerType,
        hourStart: LocalDateTime,
        hourChecks: List<ServerHealthCheckJpaEntity>,
        serverEvents: List<ServerLifecycleEventJpaEntity>,
        deployPeriods: List<DeployPeriod>,
    ): HourlyServerStatus? {
        val hourEnd = hourStart.plusHours(1)
        val statuses = hourChecks.map { it.status }.toMutableSet()
        // 매일 꺼지는 시간은 배포 구간에서 뺀다.
        val downtimeStart = ServerPlannedDowntime.startOf(hourStart.toLocalDate())
        val downtimeEnd = ServerPlannedDowntime.endOf(hourStart.toLocalDate())
        if (deployPeriods.any {
                it.overlaps(hourStart, minOf(hourEnd, downtimeStart)) || it.overlaps(maxOf(hourStart, downtimeEnd), hourEnd)
            }
        ) {
            statuses += ServerStatus.DEPLOYING
        }
        // 확인 기록이 없어도 그 시간에 서버가 시작됐다면 가동 중이었다고 본다.
        if (statuses.isEmpty() &&
            serverEvents.any { it.eventType == ServerLifecycleEventType.STARTED && it.occurredAt.isWithin(hourStart, hourEnd) }
        ) {
            statuses += ServerStatus.OPERATIONAL
        }
        if (statuses.isEmpty()) return null

        val successfulChecks = hourChecks.filter { it.status == ServerStatus.OPERATIONAL }
        val responseTimes = successfulChecks.mapNotNull { it.responseTimeMs }
        return HourlyServerStatus(
            serverType = serverType,
            hourStart = hourStart,
            status = ServerStatus.mostSevereOf(statuses),
            totalCount = hourChecks.size,
            successCount = successfulChecks.size,
            avgResponseTimeMs = if (responseTimes.isEmpty()) null else responseTimes.average().roundToLong(),
        )
    }

    // 정상 종료(STOPPED) 뒤 다시 시작(STARTED)될 때까지를 배포 구간으로 본다. 아직 시작되지 않았다면 now까지다.
    // 매일 꺼지는 시간의 종료는 배포를 시작한 것이 아니다. 그때까지 서버가 켜져 있었으므로 앞선 배포 구간도 끝난 것으로 본다.
    private fun deployPeriodsOf(
        sortedEvents: List<ServerLifecycleEventJpaEntity>,
        now: LocalDateTime,
    ): List<DeployPeriod> {
        val periods = mutableListOf<DeployPeriod>()
        var stoppedAt: LocalDateTime? = null
        sortedEvents.forEach { event ->
            if (event.eventType == ServerLifecycleEventType.STOPPED && !ServerPlannedDowntime.isPlannedStop(event.occurredAt)) {
                if (stoppedAt == null) stoppedAt = event.occurredAt
            } else {
                stoppedAt?.let { periods += DeployPeriod(it, event.occurredAt) }
                stoppedAt = null
            }
        }
        stoppedAt?.let { periods += DeployPeriod(it, now) }
        return periods
    }

    private fun LocalDateTime.isWithin(
        start: LocalDateTime,
        end: LocalDateTime,
    ): Boolean = !isBefore(start) && isBefore(end)

    private data class DeployPeriod(
        val start: LocalDateTime,
        val end: LocalDateTime,
    ) {
        fun overlaps(
            rangeStart: LocalDateTime,
            rangeEnd: LocalDateTime,
        ): Boolean = rangeStart.isBefore(rangeEnd) && start.isBefore(rangeEnd) && end.isAfter(rangeStart)
    }
}
