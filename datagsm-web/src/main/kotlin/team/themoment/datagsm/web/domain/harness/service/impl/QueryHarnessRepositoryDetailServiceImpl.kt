package team.themoment.datagsm.web.domain.harness.service.impl

import org.springframework.stereotype.Service
import org.springframework.web.client.RestClientException
import team.themoment.datagsm.common.domain.harness.dto.response.HarnessRepositoryDetailResDto
import team.themoment.datagsm.web.domain.harness.mapper.HarnessResponseMapper
import team.themoment.datagsm.web.domain.harness.service.QueryHarnessRepositoryDetailService
import team.themoment.datagsm.web.domain.harness.support.HarnessGithubAccessor
import team.themoment.datagsm.web.domain.harness.support.HarnessSyncWorkflowAccessor
import team.themoment.datagsm.web.domain.harness.util.HarnessSelectionResolver
import team.themoment.datagsm.web.global.thirdparty.github.GithubApiClient
import team.themoment.sdk.exception.ExpectedException
import team.themoment.sdk.logging.logger.logger

@Service
class QueryHarnessRepositoryDetailServiceImpl(
    private val harnessGithubAccessor: HarnessGithubAccessor,
    private val githubApiClient: GithubApiClient,
    private val harnessSyncWorkflowAccessor: HarnessSyncWorkflowAccessor,
) : QueryHarnessRepositoryDetailService {
    companion object {
        private const val RECENT_SYNC_PULL_REQUEST_LIMIT = 10
    }

    override fun execute(
        owner: String,
        repo: String,
    ): HarnessRepositoryDetailResDto {
        val context = harnessGithubAccessor.loadContext(owner, repo)
        val repository = context.repository
        val pullRequests =
            githubApiClient.listRecentPullRequests(context.installationToken, repository.owner, repository.repo, "all")
        val syncBranches = context.syncBranches
        // 상세 화면은 실행 기록이 없어도 열려야 하므로 읽지 못하면 비워 둔다
        val latestSyncRun =
            try {
                harnessSyncWorkflowAccessor.findLatestRun(repository)?.let { HarnessResponseMapper.toSyncRun(it) }
            } catch (e: ExpectedException) {
                logger().warn("Failed to read harness sync runs of {}", repository.fullName, e)
                null
            } catch (e: RestClientException) {
                logger().warn("Failed to read harness sync runs of {}", repository.fullName, e)
                null
            }

        return HarnessRepositoryDetailResDto(
            owner = repository.owner,
            repo = repository.repo,
            fullName = repository.fullName,
            defaultBranch = context.defaultBranch,
            configSource = context.configSource,
            config = HarnessResponseMapper.toConfig(context.manifest, context.config),
            items = HarnessResponseMapper.toItems(context.manifest, context.config),
            staleOverrideIds = HarnessSelectionResolver.findStaleOverrideIds(context.manifest, context.config),
            openConfigPullRequest =
                pullRequests
                    .firstOrNull { it.state == "open" && it.head.ref.startsWith(HarnessGithubAccessor.CONFIG_BRANCH_PREFIX) }
                    ?.let { HarnessResponseMapper.toPullRequest(it) },
            recentSyncPullRequests =
                pullRequests
                    .filter { it.head.ref in syncBranches }
                    .take(RECENT_SYNC_PULL_REQUEST_LIMIT)
                    .map { HarnessResponseMapper.toPullRequest(it) },
            latestSyncRun = latestSyncRun,
        )
    }
}
