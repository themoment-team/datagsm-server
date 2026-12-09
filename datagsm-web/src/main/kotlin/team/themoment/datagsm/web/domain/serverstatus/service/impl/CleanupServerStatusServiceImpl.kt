package team.themoment.datagsm.web.domain.serverstatus.service.impl

import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerStatusRetention
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerType
import team.themoment.datagsm.common.domain.serverstatus.repository.ServerHealthCheckJpaRepository
import team.themoment.datagsm.common.domain.serverstatus.repository.ServerLifecycleEventJpaRepository
import team.themoment.datagsm.common.domain.serverstatus.repository.ServerStatusChangeJpaRepository
import team.themoment.datagsm.common.domain.serverstatus.repository.ServerStatusHourlyJpaRepository
import team.themoment.datagsm.web.domain.serverstatus.service.CleanupServerStatusService
import team.themoment.sdk.logging.logger.logger
import java.time.Clock
import java.time.LocalDateTime

@Service
class CleanupServerStatusServiceImpl(
    private val serverHealthCheckJpaRepository: ServerHealthCheckJpaRepository,
    private val serverStatusHourlyJpaRepository: ServerStatusHourlyJpaRepository,
    private val serverLifecycleEventJpaRepository: ServerLifecycleEventJpaRepository,
    private val serverStatusChangeJpaRepository: ServerStatusChangeJpaRepository,
    private val clock: Clock = Clock.systemDefaultZone(),
) : CleanupServerStatusService {
    // 서버별 마지막 상태 변경과 시작·종료 기록은 기간이 지나도 남긴다.
    // 지우면 오래 안정적이던 서버의 현재 상태와 배포 중 여부를 판단할 기준이 사라진다.
    @Transactional
    override fun execute() {
        val now = LocalDateTime.now(clock)
        val healthCheckCutoff = now.minusDays(ServerStatusRetention.HEALTH_CHECK_DAYS)
        val historyCutoff = now.minusDays(ServerStatusRetention.HISTORY_DAYS)

        val deletedHealthChecks = serverHealthCheckJpaRepository.deleteAllCheckedBefore(healthCheckCutoff)
        val deletedHourlyStatuses = serverStatusHourlyJpaRepository.deleteAllHourStartBefore(historyCutoff)

        val latestEventIds =
            ServerType.entries.mapNotNull { serverLifecycleEventJpaRepository.findTopByServerTypeOrderByOccurredAtDescIdDesc(it)?.id }
        val deletedLifecycleEvents =
            if (latestEventIds.isEmpty()) {
                serverLifecycleEventJpaRepository.deleteAllOccurredBefore(historyCutoff)
            } else {
                serverLifecycleEventJpaRepository.deleteAllOccurredBeforeExcept(historyCutoff, latestEventIds)
            }

        val latestChangeIds =
            ServerType.entries.mapNotNull { serverStatusChangeJpaRepository.findTopByServerTypeOrderByChangedAtDescIdDesc(it)?.id }
        val deletedStatusChanges =
            if (latestChangeIds.isEmpty()) {
                serverStatusChangeJpaRepository.deleteAllChangedBefore(historyCutoff)
            } else {
                serverStatusChangeJpaRepository.deleteAllChangedBeforeExcept(historyCutoff, latestChangeIds)
            }

        logger().info(
            "Deleted {} health checks, {} hourly statuses, {} lifecycle events and {} status changes",
            deletedHealthChecks,
            deletedHourlyStatuses,
            deletedLifecycleEvents,
            deletedStatusChanges,
        )
    }
}
