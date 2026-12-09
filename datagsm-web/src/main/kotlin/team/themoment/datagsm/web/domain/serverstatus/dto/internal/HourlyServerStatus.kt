package team.themoment.datagsm.web.domain.serverstatus.dto.internal

import team.themoment.datagsm.common.domain.serverstatus.entity.ServerStatusHourlyJpaEntity
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerStatus
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerType
import java.time.LocalDateTime
import kotlin.math.roundToLong

data class HourlyServerStatus(
    val serverType: ServerType,
    val hourStart: LocalDateTime,
    val status: ServerStatus,
    val totalCount: Int,
    val successCount: Int,
    val avgResponseTimeMs: Long?,
) {
    val uptime: Double?
        get() = uptimeOf(successCount.toLong(), totalCount.toLong())

    companion object {
        fun from(entity: ServerStatusHourlyJpaEntity): HourlyServerStatus =
            HourlyServerStatus(
                serverType = entity.serverType,
                hourStart = entity.hourStart,
                status = entity.status,
                totalCount = entity.totalCount,
                successCount = entity.successCount,
                avgResponseTimeMs = entity.avgResponseTimeMs,
            )

        fun uptimeOf(statuses: Collection<HourlyServerStatus>): Double? =
            uptimeOf(statuses.sumOf { it.successCount.toLong() }, statuses.sumOf { it.totalCount.toLong() })

        private fun uptimeOf(
            successCount: Long,
            totalCount: Long,
        ): Double? {
            if (totalCount == 0L) return null
            return (successCount * 10_000.0 / totalCount).roundToLong() / 100.0
        }
    }
}
