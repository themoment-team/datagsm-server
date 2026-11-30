package team.themoment.datagsm.web.domain.harness.dto.internal

/** 설치된 레포를 다루는 API가 공통으로 쓰는 값. 설정은 동기화 엔진과 같이 기본 브랜치에서 읽는다 */
data class HarnessRepositoryContext(
    val repository: GithubRepositoryRef,
    val installationToken: String,
    val defaultBranch: String,
    val manifest: HarnessManifest,
    val configSource: String?,
    val config: HarnessSyncConfig,
)
