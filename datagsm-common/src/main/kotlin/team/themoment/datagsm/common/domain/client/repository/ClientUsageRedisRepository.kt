package team.themoment.datagsm.common.domain.client.repository

import org.springframework.data.redis.core.RedisCallback
import org.springframework.data.redis.core.RedisTemplate
import org.springframework.data.redis.core.script.DefaultRedisScript
import org.springframework.stereotype.Repository
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit

@Repository
class ClientUsageRedisRepository(
    private val redisTemplate: RedisTemplate<String, String>,
) {
    fun recordBatch(
        clientId: String,
        hour: Instant,
        writerId: String,
        sequence: Long,
        minutes: Map<Int, ClientUsageDelta>,
    ) {
        val args =
            buildList {
                add("batch:$writerId")
                add(sequence.toString())
                add(expiresAt(hour))
                add(failureField(writerId, sequence))
                minutes.forEach { (minute, delta) ->
                    add(minute.toString())
                    add(delta.totalRequests.toString())
                    add(delta.errorRequests.toString())
                    add(delta.peakBasisPoints?.toString().orEmpty())
                }
            }
        redisTemplate.execute(
            RECORD_SCRIPT,
            listOf(usageKey(clientId, hour)),
            *args.toTypedArray(),
        )
    }

    fun recordBatchFailure(
        clientId: String,
        hour: Instant,
        writerId: String,
        sequence: Long,
        minutes: Set<Int>,
    ) {
        val fields = minutes.map { "$it:failures" }
        redisTemplate.execute(
            RECORD_FAILURE_SCRIPT,
            listOf(usageKey(clientId, hour)),
            "batch:$writerId",
            sequence.toString(),
            expiresAt(hour),
            failureField(writerId, sequence),
            *fields.toTypedArray(),
        )
    }

    fun read(
        clientId: String,
        from: Instant,
        interval: Duration,
        count: Int,
    ): List<ClientUsageBucket> {
        val slices =
            (0 until count).flatMap { index ->
                val start = from.plus(interval.multipliedBy(index.toLong()))
                val end = start.plus(interval)
                generateSequence(start.truncatedTo(ChronoUnit.HOURS)) { it.plus(1, ChronoUnit.HOURS) }
                    .takeWhile { it < end }
                    .map { hour ->
                        val firstMinute = maxOf(0, Duration.between(hour, start).toMinutes().toInt())
                        val endMinute = minOf(60, Duration.between(hour, end).toMinutes().toInt())
                        HourSlice(index, hour, firstMinute until endMinute)
                    }.toList()
            }
        val statsByBucket =
            slices
                .chunked(PIPELINE_BATCH_SIZE)
                .flatMap { batch -> readBatch(clientId, batch) }
                .groupBy({ it.first }, { it.second })
        return List(count) { index ->
            val parts = statsByBucket.getValue(index)
            ClientUsageBucket(
                totalRequests = parts.sumOf { it.totalRequests },
                errorRequests = parts.sumOf { it.errorRequests },
                peakBasisPoints = parts.mapNotNull { it.peakBasisPoints }.maxOrNull(),
                hasFullCoverage = parts.all { it.hasFullCoverage },
            )
        }
    }

    private fun readBatch(
        clientId: String,
        slices: List<HourSlice>,
    ): List<Pair<Int, ClientUsageBucket>> {
        val results =
            redisTemplate.executePipelined(
                RedisCallback<Any?> { connection ->
                    val hashes = connection.hashCommands()
                    slices.forEach { slice ->
                        hashes.hMGet(
                            usageKey(clientId, slice.hour).encodeToByteArray(),
                            *slice.usageFields().map { it.encodeToByteArray() }.toTypedArray(),
                        )
                        hashes.hMGet(
                            coverageKey(slice.hour).encodeToByteArray(),
                            *slice.minutes.map { it.toString().encodeToByteArray() }.toTypedArray(),
                        )
                    }
                    null
                },
            )
        return slices.mapIndexed { index, slice ->
            val counters = (results[index * 2] as List<*>).chunked(FIELDS.size)
            val coverage = results[index * 2 + 1] as List<*>
            val hasPendingFailures = counters.any { ((it[3] as String?)?.toLong() ?: 0L) > 0 }
            val hasLegacyFailures = coverage.any { (((it as String?)?.toInt() ?: 0) and FAILURE_MASK) != 0 }
            slice.bucketIndex to
                ClientUsageBucket(
                    totalRequests = counters.sumOf { (it[0] as String?)?.toLong() ?: 0L },
                    errorRequests = counters.sumOf { (it[1] as String?)?.toLong() ?: 0L },
                    peakBasisPoints = counters.mapNotNull { (it[2] as String?)?.toInt() }.maxOrNull(),
                    hasFullCoverage = !hasPendingFailures && !hasLegacyFailures,
                )
        }
    }

    private data class HourSlice(
        val bucketIndex: Int,
        val hour: Instant,
        val minutes: IntRange,
    ) {
        fun usageFields(): List<String> =
            if (minutes.first == 0 && minutes.last == 59) {
                FIELDS
            } else {
                minutes.flatMap { minute -> FIELDS.map { field -> "$minute:$field" } }
            }
    }

    private companion object {
        const val PIPELINE_BATCH_SIZE = 128
        const val FAILURE_MASK = 16
        val FIELDS = listOf("total", "errors", "peak", "failures")
        val RETENTION: Duration = Duration.ofDays(35)

        fun usageKey(
            clientId: String,
            hour: Instant,
        ): String = "client_usage:v1:counts:$clientId:${hour.epochSecond}"

        fun coverageKey(hour: Instant): String = "client_usage:v1:coverage:${hour.epochSecond}"

        fun failureField(
            writerId: String,
            sequence: Long,
        ): String = "failed:$writerId:$sequence"

        fun expiresAt(hour: Instant): String {
            val endOfHour = hour.plus(1, ChronoUnit.HOURS)
            return endOfHour.plus(RETENTION).epochSecond.toString()
        }

        val RECORD_SCRIPT =
            DefaultRedisScript(
                """
                local key = KEYS[1]
                local marker = ARGV[1]
                local lastSequence = tonumber(redis.call('HGET', key, marker)) or 0
                if lastSequence >= tonumber(ARGV[2]) then
                    return 0
                end

                local failureField = ARGV[4]
                local hadFailure = redis.call('HEXISTS', key, failureField) == 1
                local updates = {marker, ARGV[2]}
                local function clearFailure(field, count)
                    local previous = tonumber(redis.call('HGET', key, field)) or 0
                    table.insert(updates, field)
                    table.insert(updates, math.max(0, previous - count))
                end
                local function addCounters(prefix, total, errors, peak)
                    local current = redis.call('HMGET', key, prefix .. 'total', prefix .. 'errors', prefix .. 'peak')
                    table.insert(updates, prefix .. 'total')
                    table.insert(updates, string.format('%.0f', (tonumber(current[1]) or 0) + total))
                    table.insert(updates, prefix .. 'errors')
                    table.insert(updates, string.format('%.0f', (tonumber(current[2]) or 0) + errors))
                    if peak and peak > (tonumber(current[3]) or -1) then
                        table.insert(updates, prefix .. 'peak')
                        table.insert(updates, peak)
                    end
                end

                local hourTotal = 0
                local hourErrors = 0
                local hourPeak = nil
                for i = 5, #ARGV, 4 do
                    local total = tonumber(ARGV[i + 1])
                    local errors = tonumber(ARGV[i + 2])
                    local peak = tonumber(ARGV[i + 3])
                    addCounters(ARGV[i] .. ':', total, errors, peak)
                    if hadFailure then
                        clearFailure(ARGV[i] .. ':failures', 1)
                    end
                    hourTotal = hourTotal + total
                    hourErrors = hourErrors + errors
                    if peak and (not hourPeak or peak > hourPeak) then
                        hourPeak = peak
                    end
                end

                addCounters('', hourTotal, hourErrors, hourPeak)
                if hadFailure then
                    clearFailure('failures', (#ARGV - 4) / 4)
                end
                redis.call('HSET', key, unpack(updates))
                if hadFailure then
                    redis.call('HDEL', key, failureField)
                end
                return redis.call('EXPIREAT', key, ARGV[3])
                """.trimIndent(),
                Long::class.java,
            )

        val RECORD_FAILURE_SCRIPT =
            DefaultRedisScript(
                """
                local key = KEYS[1]
                local lastSequence = tonumber(redis.call('HGET', key, ARGV[1])) or 0
                local failureField = ARGV[4]
                if lastSequence >= tonumber(ARGV[2]) or redis.call('HEXISTS', key, failureField) == 1 then
                    return 0
                end

                local updates = {failureField, '1'}
                local function addFailure(field, count)
                    local previous = tonumber(redis.call('HGET', key, field)) or 0
                    table.insert(updates, field)
                    table.insert(updates, previous + count)
                end
                for i = 5, #ARGV do
                    addFailure(ARGV[i], 1)
                end
                addFailure('failures', #ARGV - 4)
                redis.call('HSET', key, unpack(updates))
                return redis.call('EXPIREAT', KEYS[1], ARGV[3])
                """.trimIndent(),
                Long::class.java,
            )
    }
}

data class ClientUsageDelta(
    val totalRequests: Long,
    val errorRequests: Long,
    val peakBasisPoints: Int?,
)

data class ClientUsageBucket(
    val totalRequests: Long,
    val errorRequests: Long,
    val peakBasisPoints: Int?,
    val hasFullCoverage: Boolean,
)
