package team.themoment.datagsm.web.global.scheduler

import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import team.themoment.datagsm.web.domain.serverstatus.service.CleanupServerStatusService

@Component
class ServerStatusCleanupScheduler(
    private val cleanupServerStatusService: CleanupServerStatusService,
) {
    @Scheduled(cron = "0 40 8 * * *", zone = "Asia/Seoul")
    fun cleanupServerStatus() {
        cleanupServerStatusService.execute()
    }
}
