package team.themoment.datagsm.common.domain.harness.dto.response

import io.swagger.v3.oas.annotations.media.Schema
import team.themoment.datagsm.ksp.annotation.SdkExport

@SdkExport
data class HarnessBranchListResDto(
    @field:Schema(description = "레포지토리 기본 브랜치", example = "master")
    val defaultBranch: String,
    @field:Schema(description = "브랜치 이름 목록 (최대 1000개)", example = "[\"master\", \"develop\"]")
    val branches: List<String>,
)
