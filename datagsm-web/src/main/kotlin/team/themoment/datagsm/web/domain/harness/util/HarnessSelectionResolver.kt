package team.themoment.datagsm.web.domain.harness.util

import org.springframework.http.HttpStatus
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessManifest
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessSyncConfig
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessSyncOverride
import team.themoment.sdk.exception.ExpectedException

/**
 * 어떤 항목이 동기화되는지 계산하고, 선택 결과를 sync.yml 설정으로 되돌린다.
 * 선택 규칙은 동기화 엔진(`harness/scripts/list-installed-repos.py`의 `resolve_files`)과 같아야 한다.
 */
object HarnessSelectionResolver {
    /** 동기화될 기준 항목 id를 manifest 순서대로 돌려준다. `enabled`는 보지 않는다 */
    fun resolveSelectedItemIds(
        manifest: HarnessManifest,
        config: HarnessSyncConfig,
    ): List<String> {
        val groups = effectiveGroups(manifest, config)
        val selected = manifest.items.filter { item -> item.groups.any { it in groups } }.mapTo(mutableSetOf()) { it.id }

        config.overrides.forEach { (id, override) ->
            when (override) {
                // 없는 버전을 고정하면 엔진은 경고만 남기고 고정을 무시한다. 그룹으로 받던 항목은 그대로 받는다
                is HarnessSyncOverride.Pin -> if (manifest.hasVersion(id, override.version)) selected += id
                is HarnessSyncOverride.Toggle ->
                    when {
                        !override.selected -> selected -= id
                        manifest.findItem(id) != null -> selected += id
                    }
            }
        }
        return manifest.selectableItems.map { it.id }.filter { it in selected }
    }

    /** manifest에 없는 항목이나 없는 버전을 가리켜 동기화에 반영되지 않는 override id */
    fun findStaleOverrideIds(
        manifest: HarnessManifest,
        config: HarnessSyncConfig,
    ): List<String> =
        config.overrides
            .filterNot { (id, override) -> isKnown(manifest, id, override) }
            .keys
            .sorted()

    /**
     * 화면에서 고른 항목만 받도록 설정을 바꾼다. 그룹으로 받는 항목은 override를 남기지 않고,
     * 기존 버전 고정은 항목이 계속 선택되어 있으면 유지한다. 반영되지 않는 override는 정리한다.
     * 일부만 해제한 경우 받는 그룹은 그대로 두므로, 그 그룹에 새로 추가되는 항목은 자동으로 받는다.
     *
     * [groups]를 주면 자동으로 받는 그룹을 그 값으로 바꾼다. 빈 목록은 고른 항목만 받는 고정 선택이다.
     * 고른 항목이 없어도 [groups]를 주면 그 값을 따르므로, 해제한 항목은 받지 않고 그 그룹에 새로 추가되는 항목만 받는다.
     * null이면 기존 그룹을 유지하되, 고른 항목이 없으면 고정 선택으로 바꾼다.
     *
     * [knownGroups]는 manifest에 없어도 허용할 그룹이다. 상세 응답은 기본 브랜치 설정의 그룹을 보여주므로,
     * 대상 브랜치가 달라도 그 값을 그대로 다시 보낼 수 있게 넘긴다.
     */
    fun applySelection(
        manifest: HarnessManifest,
        config: HarnessSyncConfig,
        selectedItemIds: Collection<String>,
        enabled: Boolean,
        groups: List<String>? = null,
        knownGroups: Collection<String> = emptyList(),
    ): HarnessSyncConfig {
        val selectableIds = manifest.selectableItems.map { it.id }.toSet()
        if (!selectableIds.containsAll(selectedItemIds)) {
            throw ExpectedException("선택할 수 없는 동기화 항목이 포함되어 있습니다.", HttpStatus.BAD_REQUEST)
        }
        // manifest에서 사라졌어도 레포 설정에 이미 적혀 있던 그룹은 다시 보내도 받는다
        val allowedGroups = manifest.groupNames + config.groups.orEmpty() + knownGroups
        if (groups != null && !allowedGroups.containsAll(groups)) {
            throw ExpectedException("선택할 수 없는 동기화 그룹이 포함되어 있습니다.", HttpStatus.BAD_REQUEST)
        }

        val nextGroups =
            when {
                // 실제로 받는 그룹이 같으면 기본 그룹을 따르던 설정을 명시 값으로 바꾸지 않는다
                groups != null && groups.toSet() == effectiveGroups(manifest, config).toSet() -> config.groups
                groups != null -> groups.distinct()
                // 아무것도 고르지 않았다면 그룹을 명시적으로 비운다. 그러지 않으면 기본 그룹에 새 항목이 추가될 때 다시 받게 된다
                selectedItemIds.isEmpty() -> emptyList()
                else -> config.groups
            }
        val receivingGroups = nextGroups ?: manifest.defaults
        val overrides =
            manifest.selectableItems
                .mapNotNull { item ->
                    val coveredByGroup = item.groups.any { it in receivingGroups }
                    val pinned =
                        (config.overrides[item.id] as? HarnessSyncOverride.Pin)
                            ?.takeIf { manifest.hasVersion(item.id, it.version) }
                    val override =
                        when {
                            item.id in selectedItemIds -> pinned ?: HarnessSyncOverride.Toggle(true).takeUnless { coveredByGroup }
                            coveredByGroup -> HarnessSyncOverride.Toggle(false)
                            else -> null
                        }
                    override?.let { item.id to it }
                }.toMap()

        return config.copy(enabled = enabled, groups = nextGroups, overrides = overrides)
    }

    private fun effectiveGroups(
        manifest: HarnessManifest,
        config: HarnessSyncConfig,
    ): List<String> = config.groups ?: manifest.defaults

    private fun isKnown(
        manifest: HarnessManifest,
        id: String,
        override: HarnessSyncOverride,
    ): Boolean =
        manifest.findItem(id) != null &&
            (override !is HarnessSyncOverride.Pin || manifest.hasVersion(id, override.version))
}
