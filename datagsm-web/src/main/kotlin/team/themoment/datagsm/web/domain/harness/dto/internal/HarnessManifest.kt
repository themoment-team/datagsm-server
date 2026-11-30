package team.themoment.datagsm.web.domain.harness.dto.internal

data class HarnessManifest(
    val items: List<HarnessManifestItem>,
    val defaults: List<String>,
) {
    private val itemsById: Map<String, HarnessManifestItem> = items.associateBy { it.id }

    /** 사용자가 직접 켜고 끌 수 있는 항목. 버전 고정 항목(`<id>@vN`)은 기준 항목의 override 값으로만 고른다 */
    val selectableItems: List<HarnessManifestItem>
        get() = items.filterNot { it.isVersioned }

    fun findItem(id: String): HarnessManifestItem? = itemsById[id]

    fun hasVersion(
        id: String,
        version: String,
    ): Boolean = "$id@$version" in itemsById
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

enum class HarnessDomain(
    val value: String,
) {
    FRONTEND("frontend"),
    BACKEND("backend"),
    COMMON("common"),
    ;

    companion object {
        fun from(value: String): HarnessDomain? = entries.firstOrNull { it.value == value }
    }
}
