package team.themoment.datagsm.oauth.userinfo.domain.userinfo.service

import org.springframework.boot.web.server.context.WebServerApplicationContext
import org.springframework.context.SmartLifecycle
import org.springframework.dao.DataAccessException
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import team.themoment.datagsm.common.domain.client.repository.ClientUsageDelta
import team.themoment.datagsm.common.domain.client.repository.ClientUsageRedisRepository
import team.themoment.sdk.logging.logger.logger
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

@Component
class ClientUsageRecorder(
    private val repository: ClientUsageRedisRepository,
    private val clock: Clock = Clock.systemUTC(),
) : SmartLifecycle {
    private val writerId = UUID.randomUUID().toString()
    private val bufferLock = Any()
    private var buffer = mutableMapOf<ClientHour, MutableMap<Int, ClientUsageDelta>>()
    private val pending = ArrayDeque<PendingBatch>()
    private var sequence = 0L
    private var observedSlot: Instant? = null

    @Volatile
    private var running = false

    fun record(
        clientId: String,
        status: Int,
        peakBasisPoints: Int?,
    ) {
        synchronized(bufferLock) {
            val completedAt = clock.instant()
            val hour = completedAt.truncatedTo(ChronoUnit.HOURS)
            val minute = Duration.between(hour, completedAt).toMinutes().toInt()
            val minutes = buffer.getOrPut(ClientHour(clientId, hour)) { mutableMapOf() }
            val previous = minutes[minute]
            val peak = maxOf(previous?.peakBasisPoints ?: -1, peakBasisPoints ?: -1)
            minutes[minute] =
                ClientUsageDelta(
                    totalRequests = (previous?.totalRequests ?: 0) + 1,
                    errorRequests = (previous?.errorRequests ?: 0) + if (status in 400..599) 1 else 0,
                    peakBasisPoints = peak.takeIf { it >= 0 },
                )
        }
    }

    @Scheduled(fixedDelay = 5_000)
    @Synchronized
    fun flush() {
        if (!running) return
        try {
            val snapshotAt = flushUsage()
            val slot = Instant.ofEpochSecond(snapshotAt.epochSecond / COVERAGE_SLOT_SECONDS * COVERAGE_SLOT_SECONDS)
            val previousSlot = observedSlot
            if (previousSlot != null && previousSlot.plusSeconds(COVERAGE_SLOT_SECONDS) == slot) {
                repository.recordCoverage(previousSlot)
            }
            observedSlot = slot
        } catch (exception: DataAccessException) {
            logger().warn("Failed to flush UserInfo usage", exception)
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
        observedSlot = null
        try {
            flushUsage()
        } catch (exception: DataAccessException) {
            logger().warn("Failed to flush remaining UserInfo usage during shutdown", exception)
        }
    }

    private fun flushUsage(): Instant {
        writePending()
        val (snapshotAt, snapshot) =
            synchronized(bufferLock) {
                val entries = buffer
                buffer = mutableMapOf()
                clock.instant() to entries
            }
        if (snapshot.isNotEmpty()) {
            val batchSequence = ++sequence
            snapshot.forEach { (key, minutes) -> pending.addLast(PendingBatch(key, batchSequence, minutes)) }
            writePending()
        }
        return snapshotAt
    }

    private fun writePending() {
        while (pending.isNotEmpty()) {
            val batch = pending.first()
            // Redis remembers the latest sequence per writer and key, so retries must stay in order.
            repository.recordBatch(batch.key.clientId, batch.key.hour, writerId, batch.sequence, batch.minutes)
            pending.removeFirst()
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

    private companion object {
        const val COVERAGE_SLOT_SECONDS = 15L
    }
}
