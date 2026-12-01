package team.themoment.datagsm.web.domain.harness.service.impl

import org.springframework.stereotype.Service
import team.themoment.datagsm.common.domain.harness.dto.response.HarnessInstallUrlResDto
import team.themoment.datagsm.web.domain.harness.dto.internal.GithubRepositoryRef
import team.themoment.datagsm.web.domain.harness.service.QueryHarnessInstallUrlService
import team.themoment.datagsm.web.domain.harness.support.HarnessGithubAccessor
import team.themoment.datagsm.web.domain.harness.support.HarnessRepositoryResolver
import team.themoment.datagsm.web.global.thirdparty.github.GithubApiClient
import team.themoment.sdk.exception.ExpectedException
import team.themoment.sdk.logging.logger.logger

/**
 * GitHub App 설치 화면 주소를 만든다. 설치가 끝나면 GitHub에서 콜백을 받지 않고,
 * 화면이 레포 목록이나 상세를 다시 조회해 App으로 설치 여부를 확인한다.
 */
@Service
class QueryHarnessInstallUrlServiceImpl(
    private val harnessRepositoryResolver: HarnessRepositoryResolver,
    private val harnessGithubAccessor: HarnessGithubAccessor,
    private val githubApiClient: GithubApiClient,
) : QueryHarnessInstallUrlService {
    override fun execute(
        owner: String,
        repo: String,
    ): HarnessInstallUrlResDto {
        val repository = harnessRepositoryResolver.requireMyRepository(owner, repo)
        val installed = harnessGithubAccessor.findInstallationId(repository) != null
        val baseUrl = "https://github.com/apps/${harnessGithubAccessor.getAppSlug()}/installations/new"
        val installUrl = findOwnerId(repository)?.let { "$baseUrl/permissions?target_id=$it" } ?: baseUrl
        return HarnessInstallUrlResDto(installUrl = installUrl, installed = installed)
    }

    // 소유자 계정을 미리 고르는 것은 편의 기능이라, 조회하지 못하면 계정 선택 화면부터 시작하는 주소를 쓴다
    private fun findOwnerId(repository: GithubRepositoryRef): Long? =
        try {
            githubApiClient.findAccount(harnessGithubAccessor.sourceInstallationToken(), repository.owner)?.id
        } catch (e: ExpectedException) {
            logger().warn("Failed to find GitHub account id for {} with message {}", repository.owner, e.message)
            null
        }
}
