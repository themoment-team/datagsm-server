package team.themoment.datagsm.common.domain.serverstatus.service

import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerLifecycleEventType
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerType
import java.time.LocalDateTime

interface ServerStatusRecorder {
    fun recordLifecycleEvent(
        serverType: ServerType,
        eventType: ServerLifecycleEventType,
        occurredAt: LocalDateTime,
    )

    fun recordHealthCheck(
        serverType: ServerType,
        success: Boolean,
        responseTimeMs: Long?,
        checkedAt: LocalDateTime,
        finishedAt: LocalDateTime,
    )
}
