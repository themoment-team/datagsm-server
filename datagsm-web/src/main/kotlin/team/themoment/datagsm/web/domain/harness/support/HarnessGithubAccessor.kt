package team.themoment.datagsm.web.domain.harness.support

import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import org.springframework.web.client.RestClientException
import team.themoment.datagsm.common.domain.harness.constant.HarnessBranchName
import team.themoment.datagsm.web.domain.harness.dto.internal.GithubRepositoryRef
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessManifest
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessRepositoryContext
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessSyncConfig
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessTargetConfig
import team.themoment.datagsm.web.domain.harness.util.HarnessYamlParser
import team.themoment.datagsm.web.global.data.HarnessEnvironment
import team.themoment.datagsm.web.global.thirdparty.github.GithubApiClient
import team.themoment.datagsm.web.global.thirdparty.github.GithubAppTokenProvider
import team.themoment.sdk.exception.ExpectedException
import team.themoment.sdk.logging.logger.logger
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

/** GitHub App 설치 확인, 설치 토큰 발급, 하네스 원본(manifest) 읽기를 묶는다 */
@Component
class HarnessGithubAccessor(
    private val harnessEnvironment: HarnessEnvironment,
    private val githubAppTokenProvider: GithubAppTokenProvider,
    private val githubApiClient: GithubApiClient,
    private val harnessRepositoryResolver: HarnessRepositoryResolver,
    private val clock: Clock = Clock.systemUTC(),
) {
    @Volatile
    private var appSlug: String? = null

    @Volatile
    private var cachedManifest: Cached<HarnessManifest>? = null

    // 설치된 레포만 캐시한다. 설치 직후 재조회에서 바로 반영되도록 미설치 결과는 캐시하지 않는다
    private val installationIds = ConcurrentHashMap<String, Cached<Long>>()

    // 목록을 열 때마다 레포 수만큼 설정 파일을 읽지 않도록 동기화 활성화 여부를 짧게 캐시한다
    private val syncEnabled = ConcurrentHashMap<String, Cached<Boolean?>>()

    companion object {
        const val CONFIG_PATH = ".harness/sync.yml"
        const val CONFIG_BRANCH_PREFIX = "harness-config/"
        const val DEFAULT_SYNC_BRANCH_PREFIX = "harness-sync/"
        private val CACHE_TTL = Duration.ofSeconds(60)
        private val BRANCH_NAME = Regex(HarnessBranchName.PATTERN)

        /** 엔진(`list-installed-repos.py`)의 `SAFE_BRANCH_PREFIX_PATTERN`과 같아야 한다. 같은지 테스트가 엔진 파일과 비교한다 */
        internal const val BRANCH_PREFIX_PATTERN = """^(?![-./])(?!.*//)(?!.*\.\.)(?!.*/\.)[A-Za-z0-9._/-]+$"""
        private val BRANCH_PREFIX = Regex(BRANCH_PREFIX_PATTERN)
    }

    fun findInstallationId(repository: GithubRepositoryRef): Long? {
        val key = repository.normalizedFullName
        installationIds[key]?.takeIf { it.isValidAt(clock.instant()) }?.let { return it.value }

        val installationId =
            githubApiClient
                .findRepositoryInstallation(githubAppTokenProvider.getAppJwt(), repository.owner, repository.repo)
                ?.id
        if (installationId == null) {
            installationIds.remove(key)
        } else {
            installationIds[key] = Cached(installationId, clock.instant().plus(CACHE_TTL))
        }
        return installationId
    }

    /**
     * 설치된 레포의 기본 브랜치 `.harness/sync.yml`에서 동기화 활성화 여부를 읽는다. 파일이 없으면 엔진처럼 켜진 것으로 본다.
     * 목록 화면의 배지용이라 레포 하나를 읽지 못해도 목록 전체가 실패하지 않도록 null을 돌려준다.
     * 켜져 있어도 `base_branch`·`branch_prefix`가 엔진 검사에 걸리면 엔진이 매번 건너뛰므로 설정을 읽지 못한 것(null)으로 본다.
     */
    fun findSyncEnabled(
        repository: GithubRepositoryRef,
        installationId: Long,
    ): Boolean? {
        val key = repository.normalizedFullName
        syncEnabled[key]?.takeIf { it.isValidAt(clock.instant()) }?.let { return it.value }

        return try {
            val token = githubAppTokenProvider.getInstallationToken(installationId)
            val configSource = githubApiClient.findFileContent(token, repository.owner, repository.repo, CONFIG_PATH, ref = null)
            val config = HarnessYamlParser.parseSyncConfig(configSource)
            config.enabled
                .takeIf { !it || hasValidBranchSettings(config) }
                .also { syncEnabled[key] = Cached(it, clock.instant().plus(CACHE_TTL)) }
        } catch (e: ExpectedException) {
            logger().warn("Failed to read harness sync config of {}", repository.fullName, e)
            null
        } catch (e: RestClientException) {
            // GitHub에 닿지 못한 오류도 레포 하나 때문에 목록 전체가 실패하지 않도록 같은 방식으로 다룬다
            logger().warn("Failed to read harness sync config of {}", repository.fullName, e)
            null
        }
    }

    // 엔진의 resolve_branch_settings와 같은 검사. 값이 없으면 엔진은 기본 브랜치와 기본 접두사를 쓴다
    private fun hasValidBranchSettings(config: HarnessSyncConfig): Boolean =
        config.baseBranch?.let { BRANCH_NAME.matches(it) } != false &&
            config.branchPrefix?.let { BRANCH_PREFIX.matches(it) } != false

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

    /** 원본 manifest는 master 반영 때만 바뀌므로 짧게 캐시해 요청마다 GitHub을 다시 읽지 않는다 */
    fun loadManifest(): HarnessManifest {
        cachedManifest?.takeIf { it.isValidAt(clock.instant()) }?.let { return it.value }
        return fetchManifest().also { cachedManifest = Cached(it, clock.instant().plus(CACHE_TTL)) }
    }

    private fun fetchManifest(): HarnessManifest {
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

    /**
     * 설정 PR을 보낼 브랜치와 그 브랜치의 설정을 읽는다. 요청이 없으면 설정의 base_branch, 그것도 없으면 기본 브랜치다.
     * 대상 브랜치가 기본 브랜치와 다르면 그 브랜치의 파일을 기준으로 비교해야, 머지했을 때 기본 브랜치의 설정을 되돌리지 않는다.
     */
    fun loadTargetConfig(
        context: HarnessRepositoryContext,
        requestedBranch: String?,
    ): HarnessTargetConfig {
        val branch = requestedBranch ?: context.config.baseBranch ?: context.defaultBranch
        // base_branch는 레포 파일에서 오므로 요청 값과 같은 규칙으로 검사한 뒤 API 경로에 넣는다
        if (!BRANCH_NAME.matches(branch)) {
            throw ExpectedException(HarnessBranchName.INVALID_MESSAGE, HttpStatus.BAD_REQUEST)
        }
        val repository = context.repository
        val headSha =
            githubApiClient.findBranchHeadSha(context.installationToken, repository.owner, repository.repo, branch)
                ?: throw ExpectedException("대상 브랜치를 찾을 수 없습니다.", HttpStatus.BAD_REQUEST)
        if (branch == context.defaultBranch) {
            return HarnessTargetConfig(branch, headSha, context.configSource, context.config)
        }
        val configSource =
            githubApiClient.findFileContent(context.installationToken, repository.owner, repository.repo, CONFIG_PATH, branch)
        return HarnessTargetConfig(branch, headSha, configSource, HarnessYamlParser.parseSyncConfig(configSource))
    }

    private fun sourceRepository(): GithubRepositoryRef {
        val (owner, repo) = harnessEnvironment.source.repository.split('/', limit = 2)
        return GithubRepositoryRef(owner, repo)
    }

    private data class Cached<T>(
        val value: T,
        val expiresAt: Instant,
    ) {
        fun isValidAt(now: Instant): Boolean = now.isBefore(expiresAt)
    }
}
