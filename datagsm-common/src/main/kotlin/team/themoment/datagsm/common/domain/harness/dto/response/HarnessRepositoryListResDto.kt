package team.themoment.datagsm.common.domain.harness.dto.response

import io.swagger.v3.oas.annotations.media.Schema
import team.themoment.datagsm.ksp.annotation.SdkExport

@SdkExport
data class HarnessRepositoryListResDto(
    @field:Schema(description = "전체 레포지토리 수", example = "2")
    val totalElements: Int,
    @field:Schema(description = "레포지토리 목록")
    val repositories: List<HarnessRepositoryResDto>,
)
