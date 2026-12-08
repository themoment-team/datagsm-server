package team.themoment.datagsm.common.domain.serverstatus.service.impl

import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import team.themoment.datagsm.common.domain.serverstatus.entity.ServerHealthCheckJpaEntity
import team.themoment.datagsm.common.domain.serverstatus.entity.ServerLifecycleEventJpaEntity
import team.themoment.datagsm.common.domain.serverstatus.entity.ServerStatusChangeJpaEntity
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerDeployment
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerLifecycleEventType
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerPlannedDowntime
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerStatus
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerType
import team.themoment.datagsm.common.domain.serverstatus.repository.ServerHealthCheckJpaRepository
import team.themoment.datagsm.common.domain.serverstatus.repository.ServerLifecycleEventJpaRepository
import team.themoment.datagsm.common.domain.serverstatus.repository.ServerStatusChangeJpaRepository
import team.themoment.datagsm.common.domain.serverstatus.service.ServerStatusRecorder
import team.themoment.sdk.logging.logger.logger
import java.time.LocalDateTime

@Service
class ServerStatusRecorderImpl(
    private val serverHealthCheckJpaRepository: ServerHealthCheckJpaRepository,
    private val serverLifecycleEventJpaRepository: ServerLifecycleEventJpaRepository,
    private val serverStatusChangeJpaRepository: ServerStatusChangeJpaRepository,
) : ServerStatusRecorder {
    @Transactional
    override fun recordLifecycleEvent(
        serverType: ServerType,
        eventType: ServerLifecycleEventType,
        occurredAt: LocalDateTime,
    ) {
        saveLifecycleEvent(serverType, eventType, occurredAt)
        if (eventType == ServerLifecycleEventType.STOPPED && ServerPlannedDowntime.isPlannedStop(occurredAt)) return
        val status =
            when (eventType) {
                ServerLifecycleEventType.STARTED -> ServerStatus.OPERATIONAL
                ServerLifecycleEventType.STOPPED -> ServerStatus.DEPLOYING
            }
        recordStatusChange(serverType, status, occurredAt)
    }

    @Transactional
    override fun recordHealthCheck(
        serverType: ServerType,
        success: Boolean,
        responseTimeMs: Long?,
        checkedAt: LocalDateTime,
        finishedAt: LocalDateTime,
    ) {
        val status =
            if (success) ServerStatus.OPERATIONAL else resolveFailureStatus(serverType, checkedAt, finishedAt) ?: return
        serverHealthCheckJpaRepository.save(
            ServerHealthCheckJpaEntity().apply {
                this.serverType = serverType
                this.status = status
                this.responseTimeMs = if (success) responseTimeMs else null
                this.checkedAt = checkedAt
            },
        )
        if (success) {
            val latestStop = findLatestEvent(serverType, checkedAt)?.takeIf { it.eventType == ServerLifecycleEventType.STOPPED }
            if (latestStop != null) {
                // 종료 직후의 성공은 꺼지는 중인 서버의 응답일 수 있어, 배포 중이나 진행 중인 장애를 끝내지 않는다.
                if (latestStop.occurredAt.isAfter(checkedAt.minusSeconds(SHUTDOWN_GRACE_SECONDS))) return
                recoverMissingStart(serverType, checkedAt)
            }
        }
        recordStatusChange(serverType, status, checkedAt)
    }

    // 시작 기록이 유실되면 배포 중이 끝나지 않으므로, 종료 뒤 응답이 성공하면 시작 기록을 대신 남긴다.
    private fun recoverMissingStart(
        serverType: ServerType,
        checkedAt: LocalDateTime,
    ) {
        saveLifecycleEvent(serverType, ServerLifecycleEventType.STARTED, checkedAt)
        logger().warn("Recovered missing start event for {}", serverType)
    }

    // 확인을 시작할 때 이미 정상 종료됐거나 확인 도중 정상 종료됐다면 배포로 본다. 종료 기록 없이 실패하면 장애다.
    // finishedAt까지의 마지막 기록만 보면 확인 도중 시작된 서버의 실패를 장애로 오판하므로 두 조건을 따로 본다.
    // 매일 꺼지는 시간에는 종료된 서버를 기록하지 않는다(null). 배포 제한 시간이 지나도 켜지지 않은 서버는 장애로 본다.
    private fun resolveFailureStatus(
        serverType: ServerType,
        checkedAt: LocalDateTime,
        finishedAt: LocalDateTime,
    ): ServerStatus? {
        val stopBeforeCheck = findLatestEvent(serverType, checkedAt)?.takeIf { it.eventType == ServerLifecycleEventType.STOPPED }
        val stoppedDuringCheck =
            serverLifecycleEventJpaRepository.existsByServerTypeAndEventTypeAndOccurredAtBetween(
                serverType,
                ServerLifecycleEventType.STOPPED,
                checkedAt,
                finishedAt,
            )
        return when {
            stopBeforeCheck == null && !stoppedDuringCheck -> ServerStatus.OUTAGE
            ServerPlannedDowntime.contains(checkedAt) -> null
            stoppedDuringCheck -> ServerStatus.DEPLOYING
            stopBeforeCheck != null && checkedAt.isBefore(ServerDeployment.deadlineOf(stopBeforeCheck.occurredAt)) ->
                ServerStatus.DEPLOYING
            else -> ServerStatus.OUTAGE
        }
    }

    private fun findLatestEvent(
        serverType: ServerType,
        checkedAt: LocalDateTime,
    ): ServerLifecycleEventJpaEntity? =
        serverLifecycleEventJpaRepository.findTopByServerTypeAndOccurredAtLessThanEqualOrderByOccurredAtDescIdDesc(
            serverType,
            checkedAt,
        )

    private fun saveLifecycleEvent(
        serverType: ServerType,
        eventType: ServerLifecycleEventType,
        occurredAt: LocalDateTime,
    ) {
        serverLifecycleEventJpaRepository.save(
            ServerLifecycleEventJpaEntity().apply {
                this.serverType = serverType
                this.eventType = eventType
                this.occurredAt = occurredAt
            },
        )
    }

    // 확인을 시작한 뒤 시작·종료 기록이 먼저 저장됐다면, 늦게 끝난 확인 결과로 더 최신 상태를 덮어쓰지 않는다.
    private fun recordStatusChange(
        serverType: ServerType,
        status: ServerStatus,
        changedAt: LocalDateTime,
    ) {
        val latestChange = serverStatusChangeJpaRepository.findTopByServerTypeOrderByChangedAtDescIdDesc(serverType)
        if (latestChange != null && (latestChange.currentStatus == status || latestChange.changedAt.isAfter(changedAt))) {
            return
        }
        serverStatusChangeJpaRepository.save(
            ServerStatusChangeJpaEntity().apply {
                this.serverType = serverType
                this.previousStatus = latestChange?.currentStatus
                this.currentStatus = status
                this.changedAt = changedAt
            },
        )
    }

    companion object {
        private const val SHUTDOWN_GRACE_SECONDS = 60L
    }
}
