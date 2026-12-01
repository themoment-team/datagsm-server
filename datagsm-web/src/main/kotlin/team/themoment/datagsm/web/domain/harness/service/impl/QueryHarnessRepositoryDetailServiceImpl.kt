package team.themoment.datagsm.web.domain.harness.service.impl

import org.springframework.stereotype.Service
import team.themoment.datagsm.common.domain.harness.dto.response.HarnessRepositoryDetailResDto
import team.themoment.datagsm.web.domain.harness.mapper.HarnessResponseMapper
import team.themoment.datagsm.web.domain.harness.service.QueryHarnessRepositoryDetailService
import team.themoment.datagsm.web.domain.harness.support.HarnessGithubAccessor
import team.themoment.datagsm.web.domain.harness.util.HarnessSelectionResolver
import team.themoment.datagsm.web.global.thirdparty.github.GithubApiClient

@Service
class QueryHarnessRepositoryDetailServiceImpl(
    private val harnessGithubAccessor: HarnessGithubAccessor,
    private val githubApiClient: GithubApiClient,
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

        // 사람이 만든 같은 접두사의 작업 브랜치와 섞이지 않도록 동기화 엔진이 만드는 브랜치 이름과 정확히 비교한다
        val branchPrefix = context.config.branchPrefix ?: HarnessGithubAccessor.DEFAULT_SYNC_BRANCH_PREFIX
        val syncBaseBranch = context.config.baseBranch ?: context.defaultBranch
        val syncBranches = setOf("${branchPrefix.trimEnd('/')}/$syncBaseBranch", "${branchPrefix}default")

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
        )
    }
}
