package team.themoment.datagsm.web.domain.harness.dto.internal

import team.themoment.datagsm.common.domain.harness.constant.HarnessDomain

data class HarnessManifest(
    val items: List<HarnessManifestItem>,
    val defaults: List<String>,
) {
    private val itemsById: Map<String, HarnessManifestItem> = items.associateBy { it.id }

    /** 사용자가 직접 켜고 끌 수 있는 항목. 버전 고정 항목(`<id>@vN`)은 기준 항목의 override 값으로만 고른다 */
    val selectableItems: List<HarnessManifestItem>
        get() = items.filterNot { it.isVersioned }

    /** sync.yml의 groups에 쓸 수 있는 그룹 이름. 항목이 속한 그룹과 기본 그룹을 합친 것이다 */
    val groupNames: Set<String>
        get() = defaults.toSet() + items.flatMap { it.groups }

    fun findItem(id: String): HarnessManifestItem? = itemsById[id]

    fun hasVersion(
        id: String,
        version: String,
    ): Boolean = "$id@$version" in itemsById

    /** `<id>@vN` 항목에서 고정할 수 있는 버전(`vN`) 목록을 manifest 순서대로 돌려준다 */
    fun versionsOf(id: String): List<String> = items.filter { it.id.startsWith("$id@") }.map { it.id.substringAfter('@') }
}

data class HarnessManifestItem(
    val id: String,
    val src: String,
    val dest: String,
    val groups: List<String>,
    val domain: HarnessDomain?,
) {
    val isVersioned: Boolean
        get() = '@' in id
}
