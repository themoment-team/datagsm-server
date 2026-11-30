package team.themoment.datagsm.common.domain.harness.dto.response

import io.swagger.v3.oas.annotations.media.Schema
import team.themoment.datagsm.ksp.annotation.SdkExport

@SdkExport
data class HarnessProjectResDto(
    @field:Schema(description = "프로젝트 ID", example = "1")
    val id: Long,
    @field:Schema(description = "프로젝트 이름", example = "DataGSM")
    val name: String,
)
