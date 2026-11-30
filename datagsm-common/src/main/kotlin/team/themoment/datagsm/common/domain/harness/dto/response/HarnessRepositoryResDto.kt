package team.themoment.datagsm.common.domain.harness.dto.response

import io.swagger.v3.oas.annotations.media.Schema
import team.themoment.datagsm.ksp.annotation.SdkExport

@SdkExport
data class HarnessRepositoryResDto(
    @field:Schema(description = "레포지토리 소유자(사용자 또는 조직)", example = "themoment-team")
    val owner: String,
    @field:Schema(description = "레포지토리 이름", example = "datagsm-server")
    val repo: String,
    @field:Schema(description = "owner/repo 형식의 전체 이름", example = "themoment-team/datagsm-server")
    val fullName: String,
    @field:Schema(description = "GitHub 레포지토리 주소", example = "https://github.com/themoment-team/datagsm-server")
    val url: String,
    @field:Schema(description = "AI 하네스 GitHub App 설치 여부", example = "true")
    val installed: Boolean,
    @field:Schema(description = "이 레포지토리를 등록한 내 프로젝트 목록")
    val projects: List<HarnessProjectResDto>,
)
