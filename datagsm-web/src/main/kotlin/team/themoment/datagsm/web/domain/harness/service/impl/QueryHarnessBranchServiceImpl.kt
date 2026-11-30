package team.themoment.datagsm.web.domain.harness.service.impl

import org.springframework.stereotype.Service
import team.themoment.datagsm.common.domain.harness.dto.response.HarnessBranchListResDto
import team.themoment.datagsm.web.domain.harness.service.QueryHarnessBranchService
import team.themoment.datagsm.web.domain.harness.support.HarnessGithubAccessor
import team.themoment.datagsm.web.domain.harness.support.HarnessRepositoryResolver
import team.themoment.datagsm.web.global.thirdparty.github.GithubApiClient

@Service
class QueryHarnessBranchServiceImpl(
    private val harnessRepositoryResolver: HarnessRepositoryResolver,
    private val harnessGithubAccessor: HarnessGithubAccessor,
    private val githubApiClient: GithubApiClient,
) : QueryHarnessBranchService {
    override fun execute(
        owner: String,
        repo: String,
    ): HarnessBranchListResDto {
        val repository = harnessRepositoryResolver.requireMyRepository(owner, repo)
        val token = harnessGithubAccessor.requireInstallationToken(repository)
        val repositoryInfo = githubApiClient.getRepository(token, repository.owner, repository.repo)
        return HarnessBranchListResDto(
            defaultBranch = repositoryInfo.defaultBranch,
            branches = githubApiClient.listBranchNames(token, repository.owner, repository.repo),
        )
    }
}
