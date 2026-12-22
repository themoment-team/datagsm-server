package team.themoment.datagsm.common.domain.harness.dto.response

import io.swagger.v3.oas.annotations.media.Schema
import team.themoment.datagsm.ksp.annotation.SdkExport

@SdkExport
data class HarnessRepositoryResDto(
    @field:Schema(
        description = "레포지토리 소유자(사용자 또는 조직). 지원하지 않는 주소면 null",
        example = "themoment-team",
        nullable = true,
    )
    val owner: String?,
    @field:Schema(description = "레포지토리 이름. 지원하지 않는 주소면 null", example = "datagsm-server", nullable = true)
    val repo: String?,
    @field:Schema(
        description = "owner/repo 형식의 전체 이름. 지원하지 않는 주소면 null",
        example = "themoment-team/datagsm-server",
        nullable = true,
    )
    val fullName: String?,
    @field:Schema(
        description = "레포지토리 주소. 지원하는 레포는 GitHub 주소, 지원하지 않는 주소는 프로젝트에 등록된 http(s) 주소 그대로",
        example = "https://github.com/themoment-team/datagsm-server",
    )
    val url: String,
    @field:Schema(
        description = "AI 하네스를 쓸 수 있는 주소인지 여부. github.com/<owner>/<repo> 형식만 지원하며 GitLab 등 다른 저장소는 false",
        example = "true",
    )
    val supported: Boolean,
    @field:Schema(description = "AI 하네스 GitHub App 설치 여부. 지원하지 않는 주소면 false", example = "true")
    val installed: Boolean,
    @field:Schema(
        description =
            "기본 브랜치 .harness/sync.yml 기준 동기화 활성화 여부. 설정 파일이 없으면 true. " +
                "설치되지 않았거나 지원하지 않는 주소, 또는 설정을 읽지 못했으면 null. " +
                "레포별로 1분 동안 캐시하므로 설정 PR을 머지한 직후에는 상세 조회와 다를 수 있음",
        example = "true",
        nullable = true,
    )
    val enabled: Boolean?,
    @field:Schema(description = "이 레포지토리를 등록한 내 프로젝트 목록")
    val projects: List<HarnessProjectResDto>,
)
