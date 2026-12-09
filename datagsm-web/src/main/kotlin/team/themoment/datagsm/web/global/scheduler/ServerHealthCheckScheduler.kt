package team.themoment.datagsm.web.global.scheduler

import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import team.themoment.datagsm.web.domain.serverstatus.service.CheckServerHealthService

@Component
class ServerHealthCheckScheduler(
    private val checkServerHealthService: CheckServerHealthService,
) {
    @Scheduled(cron = "0 * * * * *", zone = "Asia/Seoul")
    fun checkServerHealth() {
        checkServerHealthService.execute()
    }
}
