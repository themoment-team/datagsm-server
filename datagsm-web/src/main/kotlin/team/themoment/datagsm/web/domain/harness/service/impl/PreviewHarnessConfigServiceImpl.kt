package team.themoment.datagsm.web.domain.harness.service.impl

import org.springframework.stereotype.Service
import team.themoment.datagsm.common.domain.harness.dto.request.PreviewHarnessConfigReqDto
import team.themoment.datagsm.common.domain.harness.dto.response.HarnessConfigPreviewResDto
import team.themoment.datagsm.web.domain.harness.service.PreviewHarnessConfigService
import team.themoment.datagsm.web.domain.harness.support.HarnessGithubAccessor
import team.themoment.datagsm.web.domain.harness.util.HarnessConfigChangePlanner

@Service
class PreviewHarnessConfigServiceImpl(
    private val harnessGithubAccessor: HarnessGithubAccessor,
) : PreviewHarnessConfigService {
    override fun execute(
        owner: String,
        repo: String,
        reqDto: PreviewHarnessConfigReqDto,
    ): HarnessConfigPreviewResDto {
        val context = harnessGithubAccessor.loadContext(owner, repo)
        val change = HarnessConfigChangePlanner.plan(context.manifest, context.config, reqDto.selectedItemIds, reqDto.enabled)
        return HarnessConfigPreviewResDto(
            content = change.content,
            currentContent = context.configSource,
            changed = change.changed,
            addedItemIds = change.addedItemIds,
            removedItemIds = change.removedItemIds,
            removedStaleOverrideIds = change.removedStaleOverrideIds,
        )
    }
}
