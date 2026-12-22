package team.themoment.datagsm.common.domain.serverstatus.entity.constant

import java.time.LocalDateTime

object ServerDeployment {
    // 배포 스크립트의 제한 시간 5분(appspec.yml)에 서버가 시작되는 시간을 더해 여유를 둔 값이다.
    private const val TIMEOUT_MINUTES = 10L

    /** 정상 종료된 서버를 배포 중으로 보는 마지막 시각. 매일 꺼지는 시간이 먼저 오면 그때까지만 배포 중이다. */
    fun deadlineOf(stoppedAt: LocalDateTime): LocalDateTime {
        val deadline = stoppedAt.plusMinutes(TIMEOUT_MINUTES)
        val downtimeStart = ServerPlannedDowntime.startOf(deadline.toLocalDate())
        return if (stoppedAt.isBefore(downtimeStart)) minOf(deadline, downtimeStart) else deadline
    }
}
