package team.themoment.datagsm.common.domain.serverstatus.listener

import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.ContextClosedEvent
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Component
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerLifecycleEventType
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerType
import team.themoment.datagsm.common.domain.serverstatus.service.ServerStatusRecorder
import team.themoment.sdk.logging.logger.logger
import java.time.Clock
import java.time.LocalDateTime

@Component
class ServerLifecycleListener(
    private val serverStatusRecorder: ServerStatusRecorder,
    @param:Value("\${spring.application.name:}") private val applicationName: String,
    private val clock: Clock = Clock.systemDefaultZone(),
) {
    @EventListener
    fun handleApplicationReady(event: ApplicationReadyEvent) {
        record(ServerLifecycleEventType.STARTED)
    }

    @EventListener
    fun handleContextClosed(event: ContextClosedEvent) {
        if (event.applicationContext.parent != null) return
        record(ServerLifecycleEventType.STOPPED)
    }

    // 기록 실패가 서버 시작이나 종료를 막지 않도록 예외를 로그로만 남긴다.
    private fun record(eventType: ServerLifecycleEventType) {
        val serverType = ServerType.fromApplicationName(applicationName)
        if (serverType == null) {
            logger().warn("Skipped recording server lifecycle event for unknown application {}", applicationName)
            return
        }
        try {
            serverStatusRecorder.recordLifecycleEvent(serverType, eventType, LocalDateTime.now(clock))
            logger().info("Recorded server lifecycle event {} for {}", eventType, serverType)
        } catch (e: Exception) {
            logger().error("Failed to record server lifecycle event {} for {}", eventType, serverType, e)
        }
    }
}
