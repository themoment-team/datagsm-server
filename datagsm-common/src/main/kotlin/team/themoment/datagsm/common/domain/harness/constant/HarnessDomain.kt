package team.themoment.datagsm.common.domain.harness.constant

import team.themoment.datagsm.ksp.annotation.SdkExport

/** sync-manifest.yml의 `domain` 값. 동기화 항목 화면의 분류에만 쓰인다 */
@SdkExport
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
