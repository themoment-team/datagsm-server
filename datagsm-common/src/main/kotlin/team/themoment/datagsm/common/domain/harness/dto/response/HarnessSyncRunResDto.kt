package team.themoment.datagsm.common.domain.harness.dto.response

import io.swagger.v3.oas.annotations.media.Schema
import team.themoment.datagsm.common.domain.harness.constant.HarnessSyncRunState
import team.themoment.datagsm.ksp.annotation.SdkExport
import java.time.Instant

@SdkExport
data class HarnessSyncRunResDto(
    @field:Schema(description = "동기화를 요청한 시각")
    val requestedAt: Instant,
    @field:Schema(description = "실행 상태", example = "IN_PROGRESS")
    val state: HarnessSyncRunState,
    @field:Schema(
        description = "GitHub Actions 실행 주소. GitHub이 실행 정보를 돌려주지 않은 드문 경우에는 동기화 워크플로 실행 목록 주소",
        example = "https://github.com/themoment-team/datagsm-server/actions/runs/123456789",
    )
    val url: String,
)
