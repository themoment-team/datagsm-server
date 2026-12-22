package team.themoment.datagsm.common.domain.serverstatus.dto.response

import io.swagger.v3.oas.annotations.media.Schema
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerStatus
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerType

data class ServerHourlyStatusResDto(
    @field:Schema(description = "서버 종류 (WEB, OPENAPI, OAUTH_AUTHORIZATION, OAUTH_USERINFO)", example = "OPENAPI")
    val serverType: ServerType,
    @field:Schema(description = "화면에 표시할 서버 이름", example = "OpenAPI")
    val serverName: String,
    @field:Schema(description = "그날의 대표 상태 (OPERATIONAL 정상, DEPLOYING 배포 중, OUTAGE 장애, NO_DATA 기록 없음)", example = "OUTAGE")
    val status: ServerStatus,
    @field:Schema(description = "그날의 가동률(%). 확인 기록이 없으면 null", example = "97.36")
    val uptime: Double?,
    @field:Schema(description = "0시부터 23시까지 시간대별 상태 (24개). 아직 지나지 않은 시간은 NO_DATA")
    val hours: List<HourlyStatusResDto>,
    @field:Schema(description = "그날의 상태 변경 기록 (오래된 순)")
    val changes: List<ServerStatusChangeResDto>,
)
