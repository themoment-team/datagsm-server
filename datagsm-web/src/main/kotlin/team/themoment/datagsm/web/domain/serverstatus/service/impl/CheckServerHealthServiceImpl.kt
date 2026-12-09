package team.themoment.datagsm.web.domain.serverstatus.service.impl

import org.springframework.stereotype.Service
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerPlannedDowntime
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerType
import team.themoment.datagsm.common.domain.serverstatus.service.ServerStatusRecorder
import team.themoment.datagsm.web.domain.serverstatus.client.ServerHealthCheckClient
import team.themoment.datagsm.web.domain.serverstatus.dto.internal.HealthCheckResult
import team.themoment.datagsm.web.domain.serverstatus.service.CheckServerHealthService
import team.themoment.datagsm.web.global.data.ServerHealthCheckEnvironment
import team.themoment.sdk.logging.logger.logger
import java.time.Clock
import java.time.LocalDateTime

@Service
class CheckServerHealthServiceImpl(
    private val serverHealthCheckClient: ServerHealthCheckClient,
    private val serverHealthCheckEnvironment: ServerHealthCheckEnvironment,
    private val serverStatusRecorder: ServerStatusRecorder,
    private val clock: Clock = Clock.systemDefaultZone(),
) : CheckServerHealthService {
    // HTTP 호출을 기다리는 동안 DB 커넥션을 잡지 않도록 트랜잭션은 서버별 기록 단계에서만 연다.
    override fun execute() {
        if (ServerPlannedDowntime.isSwitching(LocalDateTime.now(clock))) return
        ServerType.entries.forEach { serverType ->
            try {
                val checkedAt = LocalDateTime.now(clock)
                val result = checkWithRetry(serverHealthCheckEnvironment.urls.of(serverType))
                val finishedAt = LocalDateTime.now(clock)
                serverStatusRecorder.recordHealthCheck(serverType, result.success, result.responseTimeMs, checkedAt, finishedAt)
            } catch (e: Exception) {
                logger().error("Failed to record health check for {}", serverType, e)
            }
        }
    }

    // 일시적인 지연이나 끊김 한 번이 장애로 기록되지 않도록, 실패하면 한 번 더 확인해 두 번 모두 실패해야 실패로 본다.
    private fun checkWithRetry(url: String): HealthCheckResult {
        val firstResult = serverHealthCheckClient.check(url)
        return if (firstResult.success) firstResult else serverHealthCheckClient.check(url)
    }
}
