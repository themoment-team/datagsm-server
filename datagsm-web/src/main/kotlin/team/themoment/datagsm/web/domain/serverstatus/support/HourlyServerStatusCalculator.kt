package team.themoment.datagsm.web.domain.serverstatus.support

import team.themoment.datagsm.common.domain.serverstatus.entity.ServerHealthCheckJpaEntity
import team.themoment.datagsm.common.domain.serverstatus.entity.ServerLifecycleEventJpaEntity
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerDeployment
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
        if (deployPeriods.any { it.overlaps(hourStart, hourEnd) }) {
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

    // 정상 종료(STOPPED) 뒤 다음 기록까지를 배포 구간으로 보되, 배포 제한 시간을 넘긴 시간은 넣지 않는다.
    // 매일 꺼지는 시간의 종료는 배포가 아니다.
    private fun deployPeriodsOf(
        sortedEvents: List<ServerLifecycleEventJpaEntity>,
        now: LocalDateTime,
    ): List<DeployPeriod> =
        sortedEvents.mapIndexedNotNull { index, event ->
            if (event.eventType != ServerLifecycleEventType.STOPPED || ServerPlannedDowntime.isPlannedStop(event.occurredAt)) {
                return@mapIndexedNotNull null
            }
            val nextEventAt = sortedEvents.getOrNull(index + 1)?.occurredAt ?: now
            DeployPeriod(event.occurredAt, minOf(nextEventAt, ServerDeployment.deadlineOf(event.occurredAt)))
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
        ): Boolean = start.isBefore(rangeEnd) && end.isAfter(rangeStart)
    }
}
