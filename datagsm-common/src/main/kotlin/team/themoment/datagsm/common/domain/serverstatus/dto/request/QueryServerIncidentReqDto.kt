package team.themoment.datagsm.common.domain.serverstatus.dto.request

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min

data class QueryServerIncidentReqDto(
    @field:Min(1)
    @field:Max(100)
    @param:Schema(description = "조회할 최대 장애 수", defaultValue = "20", minimum = "1", maximum = "100")
    val limit: Int = 20,
)
