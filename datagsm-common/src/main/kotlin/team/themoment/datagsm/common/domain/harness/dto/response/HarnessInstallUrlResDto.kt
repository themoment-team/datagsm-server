package team.themoment.datagsm.common.domain.harness.dto.response

import io.swagger.v3.oas.annotations.media.Schema
import team.themoment.datagsm.ksp.annotation.SdkExport

@SdkExport
data class HarnessInstallUrlResDto(
    @field:Schema(
        description = "GitHub App 설치 화면 주소. 소유자 계정을 확인할 수 있으면 미리 선택되며, 설치할 레포지토리는 GitHub 화면에서 직접 고른다",
        example = "https://github.com/apps/ai-harness/installations/new/permissions?target_id=12345",
    )
    val installUrl: String,
    @field:Schema(description = "이미 설치되어 있는지 여부. 설치되어 있어도 주소에서 설치 범위를 바꿀 수 있다", example = "false")
    val installed: Boolean,
)
