package team.themoment.datagsm.web.domain.harness.service.impl

import org.springframework.stereotype.Service
import team.themoment.datagsm.common.domain.harness.dto.response.HarnessRepositoryListResDto
import team.themoment.datagsm.common.domain.harness.dto.response.HarnessRepositoryResDto
import team.themoment.datagsm.web.domain.harness.service.QueryHarnessRepositoryService
import team.themoment.datagsm.web.domain.harness.support.HarnessGithubAccessor
import team.themoment.datagsm.web.domain.harness.support.HarnessRepositoryResolver

@Service
class QueryHarnessRepositoryServiceImpl(
    private val harnessRepositoryResolver: HarnessRepositoryResolver,
    private val harnessGithubAccessor: HarnessGithubAccessor,
) : QueryHarnessRepositoryService {
    override fun execute(): HarnessRepositoryListResDto {
        val myRepositories = harnessRepositoryResolver.findMyRepositories()
        val githubRepositories =
            myRepositories.github.map { myRepository ->
                val repository = myRepository.repository
                val installationId = harnessGithubAccessor.findInstallationId(repository)
                HarnessRepositoryResDto(
                    owner = repository.owner,
                    repo = repository.repo,
                    fullName = repository.fullName,
                    url = "https://github.com/${repository.fullName}",
                    supported = true,
                    installed = installationId != null,
                    enabled = installationId?.let { harnessGithubAccessor.findSyncEnabled(repository, it) },
                    projects = myRepository.projects,
                )
            }
        val unsupportedRepositories =
            myRepositories.unsupported.map { unsupported ->
                HarnessRepositoryResDto(
                    owner = null,
                    repo = null,
                    fullName = null,
                    url = unsupported.url,
                    supported = false,
                    installed = false,
                    enabled = null,
                    projects = unsupported.projects,
                )
            }
        val repositories = githubRepositories + unsupportedRepositories
        return HarnessRepositoryListResDto(totalElements = repositories.size, repositories = repositories)
    }
}
