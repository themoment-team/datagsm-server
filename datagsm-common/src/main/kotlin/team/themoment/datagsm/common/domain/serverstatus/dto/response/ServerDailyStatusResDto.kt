package team.themoment.datagsm.common.domain.serverstatus.dto.response

import io.swagger.v3.oas.annotations.media.Schema
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerType

data class ServerDailyStatusResDto(
    @field:Schema(description = "서버 종류 (WEB, OPENAPI, OAUTH_AUTHORIZATION, OAUTH_USERINFO)", example = "OPENAPI")
    val serverType: ServerType,
    @field:Schema(description = "화면에 표시할 서버 이름", example = "OpenAPI")
    val serverName: String,
    @field:Schema(description = "조회 기간 전체 가동률(%). 확인 기록이 없으면 null", example = "99.95")
    val uptime: Double?,
    @field:Schema(description = "날짜별 상태 목록 (오래된 날짜부터)")
    val days: List<DailyStatusResDto>,
)
