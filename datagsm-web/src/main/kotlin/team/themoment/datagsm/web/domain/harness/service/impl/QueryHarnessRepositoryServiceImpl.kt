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
        val repositories =
            harnessRepositoryResolver.findMyRepositories().map { myRepository ->
                val repository = myRepository.repository
                HarnessRepositoryResDto(
                    owner = repository.owner,
                    repo = repository.repo,
                    fullName = repository.fullName,
                    url = "https://github.com/${repository.fullName}",
                    installed = harnessGithubAccessor.findInstallationId(repository) != null,
                    projects = myRepository.projects,
                )
            }
        return HarnessRepositoryListResDto(totalElements = repositories.size, repositories = repositories)
    }
}
