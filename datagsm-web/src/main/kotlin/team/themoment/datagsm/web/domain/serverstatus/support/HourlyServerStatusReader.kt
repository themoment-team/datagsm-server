package team.themoment.datagsm.web.domain.serverstatus.support

import org.springframework.stereotype.Component
import team.themoment.datagsm.common.domain.serverstatus.repository.ServerStatusHourlyJpaRepository
import team.themoment.datagsm.web.domain.serverstatus.dto.internal.HourlyServerStatus
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/**
 * 저장된 시간 단위 집계를 읽는다. 집계 스케줄러가 아직 다루지 않은 직전 시간과 현재 시간은
 * 원본 확인 기록에서 바로 계산해 화면 상태가 최대 1시간 늦어지지 않게 한다.
 */
@Component
class HourlyServerStatusReader(
    private val serverStatusHourlyJpaRepository: ServerStatusHourlyJpaRepository,
    private val hourlyServerStatusAggregator: HourlyServerStatusAggregator,
) {
    fun read(
        from: LocalDateTime,
        to: LocalDateTime,
        now: LocalDateTime,
    ): List<HourlyServerStatus> {
        val currentHourStart = now.truncatedTo(ChronoUnit.HOURS)
        val liveFrom = currentHourStart.minusHours(LIVE_HOURS - 1)

        val storedTo = minOf(to, liveFrom)
        val stored =
            if (from.isBefore(storedTo)) {
                serverStatusHourlyJpaRepository.findAllHourStartBetween(from, storedTo).map(HourlyServerStatus::from)
            } else {
                emptyList()
            }

        val liveStart = maxOf(from, liveFrom)
        val liveEnd = minOf(to, currentHourStart.plusHours(1))
        val live =
            if (liveStart.isBefore(liveEnd)) {
                hourlyServerStatusAggregator.aggregate(liveStart, liveEnd, now)
            } else {
                emptyList()
            }

        return stored + live
    }

    companion object {
        private const val LIVE_HOURS = 2L
    }
}
