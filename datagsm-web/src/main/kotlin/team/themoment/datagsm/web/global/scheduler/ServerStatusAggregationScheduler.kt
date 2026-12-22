package team.themoment.datagsm.web.global.scheduler

import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import team.themoment.datagsm.web.domain.serverstatus.service.AggregateServerStatusService

@Component
class ServerStatusAggregationScheduler(
    private val aggregateServerStatusService: AggregateServerStatusService,
) {
    // 정각에 시작한 마지막 확인이 저장된 뒤 직전 시간을 집계하도록 5분을 둔다.
    @Scheduled(cron = "0 5 * * * *", zone = "Asia/Seoul")
    fun aggregateServerStatus() {
        aggregateServerStatusService.execute()
    }
}
