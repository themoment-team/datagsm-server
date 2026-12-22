package team.themoment.datagsm.common.domain.serverstatus.dto.response

import io.swagger.v3.oas.annotations.media.Schema
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerStatus
import java.time.LocalDate

data class DailyStatusResDto(
    @field:Schema(description = "날짜", example = "2026-12-05")
    val date: LocalDate,
    @field:Schema(
        description =
            "그날의 대표 상태 (OPERATIONAL 정상, DEPLOYING 배포 중, OUTAGE 장애, NO_DATA 기록 없음). " +
                "장애 > 배포 중 > 정상 > 기록 없음 순으로 우선",
        example = "OPERATIONAL",
    )
    val status: ServerStatus,
    @field:Schema(description = "그날의 가동률(%). 확인 기록이 없으면 null", example = "100.0")
    val uptime: Double?,
)
