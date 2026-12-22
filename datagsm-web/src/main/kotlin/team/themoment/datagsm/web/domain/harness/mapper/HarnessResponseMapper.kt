package team.themoment.datagsm.web.domain.harness.mapper

import team.themoment.datagsm.common.domain.harness.constant.HarnessPullRequestState
import team.themoment.datagsm.common.domain.harness.constant.HarnessSyncRunState
import team.themoment.datagsm.common.domain.harness.dto.response.HarnessItemResDto
import team.themoment.datagsm.common.domain.harness.dto.response.HarnessPullRequestResDto
import team.themoment.datagsm.common.domain.harness.dto.response.HarnessSyncConfigResDto
import team.themoment.datagsm.common.domain.harness.dto.response.HarnessSyncRunResDto
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessManifest
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessSyncConfig
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessSyncOverride
import team.themoment.datagsm.web.domain.harness.util.HarnessSelectionResolver
import team.themoment.datagsm.web.global.thirdparty.github.dto.GithubPullRequestApiResponse
import team.themoment.datagsm.web.global.thirdparty.github.dto.GithubWorkflowRunApiResponse

object HarnessResponseMapper {
    fun toSyncRun(run: GithubWorkflowRunApiResponse): HarnessSyncRunResDto =
        HarnessSyncRunResDto(
            requestedAt = run.createdAt,
            state =
                when {
                    run.status != "completed" -> HarnessSyncRunState.IN_PROGRESS
                    run.conclusion == "success" -> HarnessSyncRunState.SUCCEEDED
                    else -> HarnessSyncRunState.FAILED
                },
            url = run.htmlUrl,
        )

    fun toPullRequest(pullRequest: GithubPullRequestApiResponse): HarnessPullRequestResDto =
        HarnessPullRequestResDto(
            number = pullRequest.number,
            title = pullRequest.title,
            url = pullRequest.htmlUrl,
            state =
                when {
                    pullRequest.mergedAt != null -> HarnessPullRequestState.MERGED
                    pullRequest.state == "open" -> HarnessPullRequestState.OPEN
                    else -> HarnessPullRequestState.CLOSED
                },
            headBranch = pullRequest.head.ref,
            baseBranch = pullRequest.base.ref,
            createdAt = pullRequest.createdAt,
            updatedAt = pullRequest.updatedAt,
            mergedAt = pullRequest.mergedAt,
        )

    fun toConfig(
        manifest: HarnessManifest,
        config: HarnessSyncConfig,
    ): HarnessSyncConfigResDto =
        HarnessSyncConfigResDto(
            enabled = config.enabled,
            groups = config.groups ?: manifest.defaults,
            usesDefaultGroups = config.groups == null,
            baseBranch = config.baseBranch,
            branchPrefix = config.branchPrefix,
            language = config.language,
            prLabel = config.prLabel,
        )

    fun toItems(
        manifest: HarnessManifest,
        config: HarnessSyncConfig,
    ): List<HarnessItemResDto> {
        val selectedIds = HarnessSelectionResolver.resolveSelectedItemIds(manifest, config).toSet()
        return manifest.selectableItems.map { item ->
            HarnessItemResDto(
                id = item.id,
                domain = item.domain,
                groups = item.groups,
                selected = item.id in selectedIds,
                pinnedVersion =
                    (config.overrides[item.id] as? HarnessSyncOverride.Pin)
                        ?.version
                        ?.takeIf { manifest.hasVersion(item.id, it) },
                availableVersions = manifest.versionsOf(item.id),
            )
        }
    }
}
