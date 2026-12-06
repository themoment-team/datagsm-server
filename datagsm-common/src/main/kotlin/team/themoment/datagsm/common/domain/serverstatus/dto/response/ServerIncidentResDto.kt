package team.themoment.datagsm.common.domain.serverstatus.dto.response

import io.swagger.v3.oas.annotations.media.Schema
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerType
import java.time.LocalDateTime

data class ServerIncidentResDto(
    @field:Schema(description = "서버 종류 (WEB, OPENAPI, OAUTH_AUTHORIZATION, OAUTH_USERINFO)", example = "OPENAPI")
    val serverType: ServerType,
    @field:Schema(description = "화면에 표시할 서버 이름", example = "OpenAPI")
    val serverName: String,
    @field:Schema(description = "장애 시작 시각", example = "2026-12-05T14:02:00")
    val startedAt: LocalDateTime,
    @field:Schema(description = "장애 종료 시각. 진행 중이면 null", example = "2026-12-05T14:40:00")
    val endedAt: LocalDateTime?,
    @field:Schema(description = "지속 시간(초). 진행 중이면 지금까지의 시간", example = "2280")
    val durationSeconds: Long,
    @field:Schema(description = "장애가 아직 진행 중인지 여부", example = "false")
    val ongoing: Boolean,
)
