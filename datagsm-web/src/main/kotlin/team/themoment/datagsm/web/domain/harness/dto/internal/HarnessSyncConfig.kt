package team.themoment.datagsm.web.domain.harness.dto.internal

/**
 * 대상 레포의 `.harness/sync.yml`. 키가 없던 값은 null로 두어 다시 쓸 때도 생략하고, 동기화 엔진의 기본값을 따르게 한다.
 */
data class HarnessSyncConfig(
    val enabled: Boolean = true,
    // null이면 manifest의 defaults를 쓴다
    val groups: List<String>? = null,
    val overrides: Map<String, HarnessSyncOverride> = emptyMap(),
    val baseBranch: String? = null,
    val branchPrefix: String? = null,
    val language: String? = null,
    val prLabel: Boolean? = null,
    // 서버가 모르는 최상위 키. 엔진에 새 키가 생겨도 웹에서 저장할 때 빠지지 않도록 그대로 다시 쓴다
    val extra: Map<Any?, Any?> = emptyMap(),
)

sealed interface HarnessSyncOverride {
    data class Toggle(
        val selected: Boolean,
    ) : HarnessSyncOverride

    /** 항목을 받되 `_archive`의 지정 버전(`v1` 등)으로 받는다 */
    data class Pin(
        val version: String,
    ) : HarnessSyncOverride
}
