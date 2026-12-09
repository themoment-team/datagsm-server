package team.themoment.datagsm.common.domain.serverstatus.dto.response

import io.swagger.v3.oas.annotations.media.Schema
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerStatus

data class HourlyStatusResDto(
    @field:Schema(description = "시간 (0~23)", example = "14")
    val hour: Int,
    @field:Schema(description = "해당 시간의 대표 상태 (OPERATIONAL 정상, DEPLOYING 배포 중, OUTAGE 장애, NO_DATA 기록 없음)", example = "OUTAGE")
    val status: ServerStatus,
    @field:Schema(description = "해당 시간의 가동률(%). 확인 기록이 없으면 null", example = "36.67")
    val uptime: Double?,
    @field:Schema(description = "정상 응답의 평균 응답 시간(ms). 정상 응답이 없으면 null", example = "49")
    val averageResponseTimeMs: Long?,
)
