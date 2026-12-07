package team.themoment.datagsm.common.domain.serverstatus.entity.constant

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * stage와 prod 서버는 매일 02:00에 꺼지고 08:00에 다시 켜진다. 이 구간은 배포 중이 아니라 기록 없음으로 본다.
 * 서버가 완전히 꺼지고 켜지는 데 걸리는 시간을 고려해 앞뒤로 여유를 둔다.
 */
object ServerPlannedDowntime {
    private val STOP_FROM = LocalTime.of(1, 59)
    private val STOPPED_BY = LocalTime.of(2, 10)
    private val START_FROM = LocalTime.of(8, 0)
    private val STARTED_BY = LocalTime.of(8, 10)

    fun startOf(date: LocalDate): LocalDateTime = date.atTime(STOP_FROM)

    fun endOf(date: LocalDate): LocalDateTime = date.atTime(STARTED_BY)

    fun contains(dateTime: LocalDateTime): Boolean = dateTime.toLocalTime() in STOP_FROM..<STARTED_BY

    fun isPlannedStop(stoppedAt: LocalDateTime): Boolean = stoppedAt.toLocalTime() in STOP_FROM..<START_FROM

    /** 서버가 꺼지거나 켜지는 중이라 health 응답으로 상태를 판단할 수 없는 시간인지 확인한다. */
    fun isSwitching(dateTime: LocalDateTime): Boolean {
        val time = dateTime.toLocalTime()
        return time in STOP_FROM..<STOPPED_BY || time in START_FROM..<STARTED_BY
    }
}
