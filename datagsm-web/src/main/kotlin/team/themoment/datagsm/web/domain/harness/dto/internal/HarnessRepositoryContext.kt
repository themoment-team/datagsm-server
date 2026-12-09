package team.themoment.datagsm.web.domain.harness.dto.internal

/** 설치된 레포를 다루는 API가 공통으로 쓰는 값. 설정은 동기화 엔진과 같이 기본 브랜치에서 읽는다 */
data class HarnessRepositoryContext(
    val repository: GithubRepositoryRef,
    val installationToken: String,
    val defaultBranch: String,
    val manifest: HarnessManifest,
    val configSource: String?,
    val config: HarnessSyncConfig,
) {
    private val branchPrefix: String
        get() = config.branchPrefix ?: DEFAULT_SYNC_BRANCH_PREFIX

    /**
     * 동기화 엔진이 파일 동기화 PR에 쓰는 브랜치 이름(`list-installed-repos.py`의 `sync_branch_name`).
     * 이 브랜치의 PR이 열려 있으면 엔진은 그 레포를 동기화하지 않는다.
     */
    val syncBranch: String
        get() = "${branchPrefix.trimEnd('/')}/${config.baseBranch ?: defaultBranch}"

    /**
     * 동기화 엔진이 만드는 PR의 브랜치 이름 전체. 파일 삭제 PR은 `<prefix>default`를 쓴다(`apply-deletions.py`).
     * 사람이 만든 같은 접두사의 작업 브랜치와 섞이지 않도록 접두사가 아니라 이름 전체로 비교한다.
     */
    val syncBranches: Set<String>
        get() = setOf(syncBranch, "${branchPrefix}default")

    companion object {
        const val DEFAULT_SYNC_BRANCH_PREFIX = "harness-sync/"
    }
}
