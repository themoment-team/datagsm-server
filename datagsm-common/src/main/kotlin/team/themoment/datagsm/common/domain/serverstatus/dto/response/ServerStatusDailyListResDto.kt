package team.themoment.datagsm.common.domain.serverstatus.dto.response

import io.swagger.v3.oas.annotations.media.Schema
import java.time.LocalDate

data class ServerStatusDailyListResDto(
    @field:Schema(description = "조회 시작일", example = "2026-09-07")
    val startDate: LocalDate,
    @field:Schema(description = "조회 종료일 (오늘)", example = "2026-12-05")
    val endDate: LocalDate,
    @field:Schema(description = "서버별 일별 상태 목록")
    val servers: List<ServerDailyStatusResDto>,
)
