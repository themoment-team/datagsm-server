package team.themoment.datagsm.common.domain.serverstatus.dto.response

import io.swagger.v3.oas.annotations.media.Schema

data class ServerIncidentListResDto(
    @field:Schema(description = "최근 장애 목록 (최근 순)")
    val incidents: List<ServerIncidentResDto>,
)
