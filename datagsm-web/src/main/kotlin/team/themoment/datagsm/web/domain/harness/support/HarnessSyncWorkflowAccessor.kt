package team.themoment.datagsm.web.domain.harness.support

import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import org.springframework.web.client.RestClientException
import team.themoment.datagsm.web.domain.harness.dto.internal.GithubRepositoryRef
import team.themoment.datagsm.web.global.data.HarnessEnvironment
import team.themoment.datagsm.web.global.thirdparty.github.GithubApiClient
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
        /** 워크플로 `run-name`이 대상 레포 앞에 붙이는 구분자. 형식이 같은지 테스트가 워크플로 파일과 비교한다 */
        internal const val TARGET_SEPARATOR = " · "
        private const val TARGET_INPUT = "target_repo"
    }

    /** 이 레포만 대상으로 실행한 가장 최근 동기화. 토큰이 설정되지 않았으면 null을 돌려준다 */
    fun findLatestRun(repository: GithubRepositoryRef): GithubWorkflowRunApiResponse? {
        val sync = harnessEnvironment.sync
        if (!sync.isConfigured) return null
        val source = harnessEnvironment.source
        // 엔진은 대상 레포 이름을 대소문자까지 정확히 비교하므로 실행 이름도 그대로 비교한다
        return githubApiClient
            .listDispatchedWorkflowRuns(sync.token, source.owner, source.repo, sync.workflow)
            .firstOrNull { it.displayTitle.endsWith(TARGET_SEPARATOR + repository.fullName) }
    }

    /**
     * 동기화를 실행하고 그 실행의 GitHub Actions 주소를 돌려준다.
     * [repository]는 GitHub이 돌려준 이름이어야 한다. 엔진이 설치 레포 이름과 대소문자까지 같은지 비교한다.
     * 실행 요청의 응답을 받지 못하면 진행 중인 이 레포의 실행을 찾아 돌려주고, 찾지 못하면 502를 던진다.
     */
    fun dispatch(repository: GithubRepositoryRef): String {
        val sync = harnessEnvironment.sync
        if (!sync.isConfigured) {
            logger().error("Failed to request harness sync because harness.sync.token is not configured")
            throw ExpectedException("지금 동기화를 사용할 수 없습니다.", HttpStatus.SERVICE_UNAVAILABLE)
        }
        val source = harnessEnvironment.source
        val run =
            try {
                githubApiClient.dispatchWorkflow(
                    token = sync.token,
                    owner = source.owner,
                    repo = source.repo,
                    workflow = sync.workflow,
                    ref = source.ref,
                    inputs = mapOf(TARGET_INPUT to repository.fullName),
                )
            } catch (e: RestClientException) {
                // 응답이 늦어 끊겨도 실행은 이미 만들어졌을 수 있다. 실행 직전에 진행 중인 실행이 없음을 확인했으므로 찾은 실행은 이번 요청의 것이다
                logger().warn("Failed to receive harness sync dispatch response for {}", repository.fullName, e)
                return findRunningUrl(repository)
                    ?: throw ExpectedException("GitHub 요청을 처리하지 못했습니다.", HttpStatus.BAD_GATEWAY)
            }
        if (run != null) {
            logger().info("Requested harness sync run {} for {}", run.workflowRunId, repository.fullName)
            return run.htmlUrl
        }

        // 실행 정보가 없어도 실행은 이미 요청됐으므로 실패로 돌려주지 않는다. 다시 누르면 같은 레포의 실행이 하나 더 쌓인다
        logger().warn("Received no run details for harness sync of {}", repository.fullName)
        return findRunningUrl(repository) ?: "https://github.com/${source.repository}/actions/workflows/${sync.workflow}"
    }

    private fun findRunningUrl(repository: GithubRepositoryRef): String? =
        try {
            findLatestRun(repository)?.takeIf { it.status != "completed" }?.htmlUrl
        } catch (e: ExpectedException) {
            logger().warn("Failed to find requested harness sync run of {}", repository.fullName, e)
            null
        } catch (e: RestClientException) {
            logger().warn("Failed to find requested harness sync run of {}", repository.fullName, e)
            null
        }
}
