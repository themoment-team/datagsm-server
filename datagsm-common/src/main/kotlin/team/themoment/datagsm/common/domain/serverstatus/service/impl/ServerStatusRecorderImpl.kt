package team.themoment.datagsm.common.domain.serverstatus.service.impl

import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import team.themoment.datagsm.common.domain.serverstatus.entity.ServerHealthCheckJpaEntity
import team.themoment.datagsm.common.domain.serverstatus.entity.ServerLifecycleEventJpaEntity
import team.themoment.datagsm.common.domain.serverstatus.entity.ServerStatusChangeJpaEntity
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerLifecycleEventType
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerStatus
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerType
import team.themoment.datagsm.common.domain.serverstatus.repository.ServerHealthCheckJpaRepository
import team.themoment.datagsm.common.domain.serverstatus.repository.ServerLifecycleEventJpaRepository
import team.themoment.datagsm.common.domain.serverstatus.repository.ServerStatusChangeJpaRepository
import team.themoment.datagsm.common.domain.serverstatus.service.ServerStatusRecorder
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
        serverLifecycleEventJpaRepository.save(
            ServerLifecycleEventJpaEntity().apply {
                this.serverType = serverType
                this.eventType = eventType
                this.occurredAt = occurredAt
            },
        )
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
    ) {
        val status = if (success) ServerStatus.OPERATIONAL else resolveFailureStatus(serverType, checkedAt)
        serverHealthCheckJpaRepository.save(
            ServerHealthCheckJpaEntity().apply {
                this.serverType = serverType
                this.status = status
                this.responseTimeMs = if (success) responseTimeMs else null
                this.checkedAt = checkedAt
            },
        )
        recordStatusChange(serverType, status, checkedAt)
    }

    // 정상 종료 기록이 남은 뒤의 응답 실패는 배포로 본다. 종료 기록 없이 실패하면 장애다.
    private fun resolveFailureStatus(
        serverType: ServerType,
        checkedAt: LocalDateTime,
    ): ServerStatus {
        val latestEvent =
            serverLifecycleEventJpaRepository.findTopByServerTypeAndOccurredAtLessThanEqualOrderByOccurredAtDescIdDesc(
                serverType,
                checkedAt,
            )
        return if (latestEvent?.eventType == ServerLifecycleEventType.STOPPED) ServerStatus.DEPLOYING else ServerStatus.OUTAGE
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
}
