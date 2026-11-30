package team.themoment.datagsm.web.domain.harness.support

import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import team.themoment.datagsm.web.domain.harness.dto.internal.GithubRepositoryRef
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessManifest
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessRepositoryContext
import team.themoment.datagsm.web.domain.harness.util.HarnessYamlParser
import team.themoment.datagsm.web.global.data.HarnessEnvironment
import team.themoment.datagsm.web.global.thirdparty.github.GithubApiClient
import team.themoment.datagsm.web.global.thirdparty.github.GithubAppTokenProvider
import team.themoment.sdk.exception.ExpectedException
import team.themoment.sdk.logging.logger.logger

/** GitHub App 설치 확인, 설치 토큰 발급, 하네스 원본(manifest) 읽기를 묶는다 */
@Component
class HarnessGithubAccessor(
    private val harnessEnvironment: HarnessEnvironment,
    private val githubAppTokenProvider: GithubAppTokenProvider,
    private val githubApiClient: GithubApiClient,
    private val harnessRepositoryResolver: HarnessRepositoryResolver,
) {
    @Volatile
    private var appSlug: String? = null

    companion object {
        const val CONFIG_PATH = ".harness/sync.yml"
        const val CONFIG_BRANCH_PREFIX = "harness-config/"
        const val DEFAULT_SYNC_BRANCH_PREFIX = "harness-sync/"
    }

    fun findInstallationId(repository: GithubRepositoryRef): Long? =
        githubApiClient
            .findRepositoryInstallation(githubAppTokenProvider.getAppJwt(), repository.owner, repository.repo)
            ?.id

    fun requireInstallationToken(repository: GithubRepositoryRef): String {
        val installationId =
            findInstallationId(repository)
                ?: throw ExpectedException("AI 하네스가 설치되지 않은 레포지토리입니다.", HttpStatus.NOT_FOUND)
        return githubAppTokenProvider.getInstallationToken(installationId)
    }

    /** 하네스 원본 레포의 설치 토큰. 공개 사용자·레포 조회처럼 대상 레포에 설치되기 전 필요한 호출에도 쓴다 */
    fun sourceInstallationToken(): String =
        findInstallationId(sourceRepository())?.let { githubAppTokenProvider.getInstallationToken(it) }
            ?: run {
                logger().error(
                    "Failed to find GitHub App installation on harness source repository {}",
                    harnessEnvironment.source.repository,
                )
                throw ExpectedException("AI 하네스 원본을 읽을 수 없습니다.", HttpStatus.SERVICE_UNAVAILABLE)
            }

    fun loadManifest(): HarnessManifest {
        val source = harnessEnvironment.source
        val repository = sourceRepository()
        val content =
            githubApiClient.findFileContent(
                sourceInstallationToken(),
                repository.owner,
                repository.repo,
                source.manifestPath,
                source.ref,
            ) ?: run {
                logger().error("Failed to find harness manifest {} on ref {}", source.manifestPath, source.ref)
                throw ExpectedException("AI 하네스 원본을 읽을 수 없습니다.", HttpStatus.SERVICE_UNAVAILABLE)
            }
        return HarnessYamlParser.parseManifest(content)
    }

    fun getAppSlug(): String = appSlug ?: githubApiClient.getApp(githubAppTokenProvider.getAppJwt()).slug.also { appSlug = it }

    /** 내 프로젝트 레포인지, App이 설치되었는지 확인한 뒤 기본 브랜치의 설정과 manifest를 함께 읽는다 */
    fun loadContext(
        owner: String,
        repo: String,
    ): HarnessRepositoryContext {
        val requested = harnessRepositoryResolver.requireMyRepository(owner, repo)
        val token = requireInstallationToken(requested)
        val repositoryInfo = githubApiClient.getRepository(token, requested.owner, requested.repo)
        val repository = GithubRepositoryRef(repositoryInfo.owner.login, repositoryInfo.fullName.substringAfter('/'))
        val configSource =
            githubApiClient.findFileContent(token, repository.owner, repository.repo, CONFIG_PATH, repositoryInfo.defaultBranch)

        return HarnessRepositoryContext(
            repository = repository,
            installationToken = token,
            defaultBranch = repositoryInfo.defaultBranch,
            manifest = loadManifest(),
            configSource = configSource,
            config = HarnessYamlParser.parseSyncConfig(configSource),
        )
    }

    private fun sourceRepository(): GithubRepositoryRef {
        val (owner, repo) = harnessEnvironment.source.repository.split('/', limit = 2)
        return GithubRepositoryRef(owner, repo)
    }
}
