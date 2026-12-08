package team.themoment.datagsm.web.domain.harness.support

import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import team.themoment.datagsm.web.domain.harness.dto.internal.GithubRepositoryRef
import team.themoment.datagsm.web.global.data.HarnessEnvironment
import team.themoment.datagsm.web.global.thirdparty.github.GithubApiClient
import team.themoment.datagsm.web.global.thirdparty.github.dto.GithubWorkflowDispatchApiResponse
import team.themoment.datagsm.web.global.thirdparty.github.dto.GithubWorkflowRunApiResponse
import team.themoment.sdk.exception.ExpectedException
import team.themoment.sdk.logging.logger.logger

/**
 * 원본 레포의 동기화 워크플로를 레포 하나만 대상으로 실행하고, 그 실행 기록을 찾는다.
 * 워크플로는 대상 레포를 지정하면 run-name을 `Sync AI Harness files · owner/repo`로 쓰므로 실행 기록을 따로 저장하지 않고 이 이름으로 찾는다.
 */
@Component
class HarnessSyncWorkflowAccessor(
    private val harnessEnvironment: HarnessEnvironment,
    private val githubApiClient: GithubApiClient,
) {
    companion object {
        private const val TARGET_SEPARATOR = " · "
        private const val TARGET_INPUT = "target_repo"
    }

    /** 이 레포만 대상으로 실행한 가장 최근 동기화. 토큰이 설정되지 않았으면 null을 돌려준다 */
    fun findLatestRun(repository: GithubRepositoryRef): GithubWorkflowRunApiResponse? {
        val sync = harnessEnvironment.sync
        if (!sync.isConfigured) return null
        val (owner, repo) = sourceRepository()
        // 엔진은 대상 레포 이름을 대소문자까지 정확히 비교하므로 실행 이름도 그대로 비교한다
        return githubApiClient
            .listDispatchedWorkflowRuns(sync.token, owner, repo, sync.workflow)
            .firstOrNull { it.displayTitle.endsWith(TARGET_SEPARATOR + repository.fullName) }
    }

    /** [repository]는 GitHub이 돌려준 이름이어야 한다. 엔진이 설치 레포 이름과 대소문자까지 같은지 비교한다 */
    fun dispatch(repository: GithubRepositoryRef): GithubWorkflowDispatchApiResponse {
        val sync = harnessEnvironment.sync
        if (!sync.isConfigured) {
            logger().error("Failed to request harness sync because harness.sync.token is not configured")
            throw ExpectedException("지금 동기화를 사용할 수 없습니다.", HttpStatus.SERVICE_UNAVAILABLE)
        }
        val (owner, repo) = sourceRepository()
        return githubApiClient.dispatchWorkflow(
            token = sync.token,
            owner = owner,
            repo = repo,
            workflow = sync.workflow,
            ref = harnessEnvironment.source.ref,
            inputs = mapOf(TARGET_INPUT to repository.fullName),
        )
    }

    private fun sourceRepository(): Pair<String, String> {
        val (owner, repo) = harnessEnvironment.source.repository.split('/', limit = 2)
        return owner to repo
    }
}
