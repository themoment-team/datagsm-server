package team.themoment.datagsm.common.domain.serverstatus.dto.response

import io.swagger.v3.oas.annotations.media.Schema
import java.time.LocalDate

data class ServerStatusDetailResDto(
    @field:Schema(description = "조회 날짜", example = "2026-12-05")
    val date: LocalDate,
    @field:Schema(description = "서버별 시간대 상태와 상태 변경 기록")
    val servers: List<ServerHourlyStatusResDto>,
)
