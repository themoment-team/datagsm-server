package team.themoment.datagsm.common.domain.serverstatus.dto.response

import io.swagger.v3.oas.annotations.media.Schema
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerStatus
import java.time.LocalDateTime

data class ServerStatusChangeResDto(
    @field:Schema(description = "상태가 바뀐 시각", example = "2026-12-05T14:02:00")
    val changedAt: LocalDateTime,
    @field:Schema(description = "이전 상태 (OPERATIONAL 정상, DEPLOYING 배포 중, OUTAGE 장애). 첫 기록이면 null", example = "OPERATIONAL")
    val previousStatus: ServerStatus?,
    @field:Schema(description = "바뀐 상태 (OPERATIONAL 정상, DEPLOYING 배포 중, OUTAGE 장애)", example = "OUTAGE")
    val currentStatus: ServerStatus,
)
