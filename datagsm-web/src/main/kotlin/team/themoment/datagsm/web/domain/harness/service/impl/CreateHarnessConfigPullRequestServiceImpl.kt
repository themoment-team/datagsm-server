package team.themoment.datagsm.web.domain.harness.service.impl

import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import team.themoment.datagsm.common.domain.harness.dto.request.CreateHarnessConfigPullRequestReqDto
import team.themoment.datagsm.common.domain.harness.dto.response.HarnessPullRequestResDto
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessConfigChange
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessRepositoryContext
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessTargetConfig
import team.themoment.datagsm.web.domain.harness.mapper.HarnessResponseMapper
import team.themoment.datagsm.web.domain.harness.service.CreateHarnessConfigPullRequestService
import team.themoment.datagsm.web.domain.harness.support.HarnessGithubAccessor
import team.themoment.datagsm.web.domain.harness.util.HarnessConfigChangePlanner
import team.themoment.datagsm.web.global.thirdparty.github.GithubApiClient
import team.themoment.sdk.exception.ExpectedException
import team.themoment.sdk.logging.logger.logger
import java.time.Clock
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.UUID

/**
 * 선택한 설정으로 `.harness/sync.yml`을 바꾸는 PR을 대상 레포에 만든다.
 * 동기화 끄기·켜기도 `enabled` 값만 바꾼 설정 PR로 처리한다.
 */
@Service
class CreateHarnessConfigPullRequestServiceImpl(
    private val harnessGithubAccessor: HarnessGithubAccessor,
    private val githubApiClient: GithubApiClient,
    private val clock: Clock = Clock.systemUTC(),
) : CreateHarnessConfigPullRequestService {
    companion object {
        const val COMMIT_MESSAGE = "chore: AI 하네스 동기화 설정 변경"

        // 동기화 엔진처럼 language가 ko인 레포는 themoment PR 제목 규칙(`[scope] 제목`, 콜론 없음)을 따른다
        const val KOREAN_PULL_REQUEST_TITLE = "[global] AI 하네스 동기화 설정 변경"
        private val BRANCH_TIMESTAMP = DateTimeFormatter.ofPattern("yyyyMMddHHmmss").withZone(ZoneOffset.UTC)
    }

    override fun execute(
        owner: String,
        repo: String,
        reqDto: CreateHarnessConfigPullRequestReqDto,
    ): HarnessPullRequestResDto {
        val context = harnessGithubAccessor.loadContext(owner, repo)
        val repository = context.repository
        val token = context.installationToken

        val target = harnessGithubAccessor.loadTargetConfig(context, reqDto.baseBranch)
        val change =
            HarnessConfigChangePlanner.plan(
                context.manifest,
                target.config,
                selectedItemIds = reqDto.selectedItemIds,
                enabled = reqDto.enabled,
                groups = reqDto.groups,
                knownGroups = context.config.groups.orEmpty(),
            )
        if (!change.changed) {
            throw ExpectedException("변경된 동기화 설정이 없습니다.", HttpStatus.BAD_REQUEST)
        }

        // 확인과 생성 사이에 잠금이 없어 거의 동시에 들어온 두 요청은 둘 다 PR을 만들 수 있다. 결과가 PR 하나 더 생기는 정도라 막지 않는다
        val hasOpenConfigPullRequest =
            githubApiClient
                .listRecentPullRequests(token, repository.owner, repository.repo, "open")
                .any { it.head.ref.startsWith(HarnessGithubAccessor.CONFIG_BRANCH_PREFIX) }
        if (hasOpenConfigPullRequest) {
            throw ExpectedException("이미 열려 있는 AI 하네스 설정 PR이 있습니다.", HttpStatus.CONFLICT)
        }

        val branch = newBranchName()
        githubApiClient.createBranch(token, repository.owner, repository.repo, branch, target.headSha)
        val pullRequest =
            try {
                githubApiClient.putFileContent(
                    token = token,
                    owner = repository.owner,
                    repo = repository.repo,
                    path = HarnessGithubAccessor.CONFIG_PATH,
                    branch = branch,
                    message = COMMIT_MESSAGE,
                    content = change.content,
                    sha = githubApiClient.findFileSha(token, repository.owner, repository.repo, HarnessGithubAccessor.CONFIG_PATH, branch),
                )
                githubApiClient.createPullRequest(
                    token = token,
                    owner = repository.owner,
                    repo = repository.repo,
                    head = branch,
                    base = target.branch,
                    title = if (context.config.language == "ko") KOREAN_PULL_REQUEST_TITLE else COMMIT_MESSAGE,
                    body = buildBody(context, target, change),
                )
            } catch (e: Exception) {
                // 실패할 때마다 대상 레포에 빈 브랜치가 쌓이지 않게 만든 브랜치를 지운다
                deleteBranchQuietly(token, repository.owner, repository.repo, branch)
                throw e
            }

        logger().info("Created harness config pull request {} on {}", pullRequest.number, repository.fullName)
        return HarnessResponseMapper.toPullRequest(pullRequest)
    }

    // 같은 초에 두 요청이 들어와도 브랜치가 겹치지 않게 짧은 임의 값을 붙인다
    private fun newBranchName(): String =
        HarnessGithubAccessor.CONFIG_BRANCH_PREFIX +
            BRANCH_TIMESTAMP.format(clock.instant()) +
            "-" +
            UUID.randomUUID().toString().take(6)

    private fun deleteBranchQuietly(
        token: String,
        owner: String,
        repo: String,
        branch: String,
    ) {
        try {
            githubApiClient.deleteBranch(token, owner, repo, branch)
        } catch (e: Exception) {
            logger().warn("Failed to delete harness config branch {} on {}/{}", branch, owner, repo, e)
        }
    }

    private fun buildBody(
        context: HarnessRepositoryContext,
        target: HarnessTargetConfig,
        change: HarnessConfigChange,
    ): String {
        val baseBranch = target.branch
        val changes =
            buildList {
                if (change.config.enabled != target.config.enabled) {
                    add(if (change.config.enabled) "- 동기화 켜기" else "- 동기화 끄기")
                }
                change.config.groups?.takeIf { it != target.config.groups }?.let { groups ->
                    add(
                        if (groups.isEmpty()) {
                            "- 자동으로 받는 그룹: 없음 (고른 항목만 받음)"
                        } else {
                            "- 자동으로 받는 그룹: ${groups.joinToString { "`$it`" }} (해제한 항목은 계속 받지 않음)"
                        },
                    )
                }
                change.addedItemIds.forEach { add("- 추가: `$it`") }
                change.removedItemIds.forEach { add("- 제거: `$it`") }
                change.removedStaleOverrideIds.forEach { add("- 정리: `$it` (manifest에 없는 항목 또는 버전)") }
            }.ifEmpty { listOf("- 버전 고정 등 동기화 설정 변경") }

        return buildString {
            appendLine("## AI 하네스 동기화 설정")
            appendLine()
            appendLine("DataGSM AI 하네스 화면에서 만든 설정 변경입니다.")
            appendLine()
            changes.forEach { appendLine(it) }
            if (baseBranch != context.defaultBranch) {
                appendLine()
                appendLine(
                    "> 동기화는 기본 브랜치(`${context.defaultBranch}`)의 `${HarnessGithubAccessor.CONFIG_PATH}`를 읽습니다. " +
                        "이 PR은 `$baseBranch`로 향하므로 기본 브랜치에 반영된 뒤부터 적용됩니다.",
                )
            }
            if (target.configSource != null) {
                appendLine()
                appendLine("> 설정 파일을 화면에서 다시 생성했으므로 기존 파일의 주석과 키 순서는 유지되지 않습니다.")
            }
            appendLine()
            appendLine("```yaml")
            appendLine(change.content.trimEnd())
            appendLine("```")
        }
    }
}
