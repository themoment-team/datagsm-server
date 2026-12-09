package team.themoment.datagsm.web.domain.harness.util

import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessConfigChange
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessManifest
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessSyncConfig

/** 미리보기와 설정 PR이 같은 결과를 쓰도록 선택 반영, 파일 생성, 변경 비교를 한 번에 한다 */
object HarnessConfigChangePlanner {
    fun plan(
        manifest: HarnessManifest,
        current: HarnessSyncConfig,
        selectedItemIds: Collection<String>,
        enabled: Boolean,
        groups: List<String>? = null,
        knownGroups: Collection<String> = emptyList(),
    ): HarnessConfigChange {
        val next =
            HarnessSelectionResolver.applySelection(
                manifest,
                current,
                selectedItemIds = selectedItemIds.toSet(),
                enabled = enabled,
                groups = groups,
                knownGroups = knownGroups,
            )
        val before = HarnessSelectionResolver.resolveSelectedItemIds(manifest, current)
        val after = HarnessSelectionResolver.resolveSelectedItemIds(manifest, next)

        return HarnessConfigChange(
            config = next,
            content = HarnessSyncConfigWriter.write(next),
            changed = next != current,
            addedItemIds = after - before.toSet(),
            removedItemIds = before - after.toSet(),
            removedStaleOverrideIds = HarnessSelectionResolver.findStaleOverrideIds(manifest, current),
        )
    }
}
