package team.themoment.datagsm.common.global.usage

import org.springframework.boot.web.server.context.WebServerApplicationContext
import org.springframework.context.SmartLifecycle
import org.springframework.dao.DataAccessException
import org.springframework.scheduling.annotation.Scheduled
import team.themoment.datagsm.common.domain.client.repository.ClientUsageDelta
import team.themoment.datagsm.common.domain.client.repository.ClientUsageRedisRepository
import team.themoment.datagsm.common.domain.client.repository.UsageScope
import team.themoment.sdk.logging.logger.logger
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

abstract class UsageRecorder(
    private val repository: ClientUsageRedisRepository,
    private val clock: Clock,
    private val scope: UsageScope,
) : SmartLifecycle {
    private val writerId = UUID.randomUUID().toString()
    private val bufferLock = Any()
    private var buffer = mutableMapOf<ClientHour, MutableMap<Int, ClientUsageDelta>>()
    private val pending = ArrayDeque<PendingBatch>()
    private var sequence = 0L

    @Volatile
    private var running = false

    protected fun recordUsage(
        clientId: String,
        status: Int,
        peakBasisPoints: Int? = null,
    ) {
        synchronized(bufferLock) {
            val completedAt = clock.instant()
            val hour = completedAt.truncatedTo(ChronoUnit.HOURS)
            val minute = Duration.between(hour, completedAt).toMinutes().toInt()
            val minutes = buffer.getOrPut(ClientHour(clientId, hour)) { mutableMapOf() }
            val previous = minutes[minute] ?: ClientUsageDelta(0, 0, null)
            val peak = maxOf(previous.peakBasisPoints ?: -1, peakBasisPoints ?: -1)
            minutes[minute] =
                previous.copy(
                    totalRequests = previous.totalRequests + 1,
                    errorRequests = previous.errorRequests + if (status in 400..599) 1 else 0,
                    peakBasisPoints = peak.takeIf { it >= 0 },
                )
        }
    }

    @Scheduled(fixedDelay = 5_000)
    @Synchronized
    fun flush() {
        if (!running) return
        try {
            writePending()
            enqueueBuffered()
            writePending()
        } catch (exception: DataAccessException) {
            logger().warn("Failed to flush usage", exception)
            pending.firstOrNull()?.let { recordFailures(listOf(it)) }
        }
    }

    override fun start() {
        running = true
    }

    override fun isRunning(): Boolean = running

    // Finish in-flight HTTP requests before the final write while Redis is still running.
    override fun getPhase(): Int = WebServerApplicationContext.GRACEFUL_SHUTDOWN_PHASE - 1

    @Synchronized
    override fun stop() {
        running = false
        enqueueBuffered()
        try {
            writePending()
        } catch (exception: DataAccessException) {
            logger().warn("Failed to flush remaining usage during shutdown", exception)
            recordFailures(pending)
        }
    }

    private fun enqueueBuffered() {
        val snapshot =
            synchronized(bufferLock) {
                val entries = buffer
                buffer = mutableMapOf()
                entries
            }
        if (snapshot.isNotEmpty()) {
            val batchSequence = ++sequence
            snapshot.forEach { (key, minutes) -> pending.addLast(PendingBatch(key, batchSequence, minutes)) }
        }
    }

    private fun writePending() {
        while (pending.isNotEmpty()) {
            val batch = pending.first()
            // Redis remembers the latest sequence per writer and key, so retries must stay in order.
            repository.recordBatch(batch.key.clientId, batch.key.hour, writerId, batch.sequence, batch.minutes, scope)
            pending.removeFirst()
        }
    }

    private fun recordFailures(batches: Iterable<PendingBatch>) {
        try {
            batches.forEach { batch ->
                repository.recordBatchFailure(batch.key.clientId, batch.key.hour, writerId, batch.sequence, batch.minutes.keys, scope)
            }
        } catch (exception: DataAccessException) {
            logger().warn("Failed to mark pending usage as incomplete", exception)
        }
    }

    private data class ClientHour(
        val clientId: String,
        val hour: Instant,
    )

    private data class PendingBatch(
        val key: ClientHour,
        val sequence: Long,
        val minutes: Map<Int, ClientUsageDelta>,
    )
}
