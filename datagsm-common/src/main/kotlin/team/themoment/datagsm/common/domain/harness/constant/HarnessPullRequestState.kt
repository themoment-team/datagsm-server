package team.themoment.datagsm.common.domain.harness.constant

import team.themoment.datagsm.ksp.annotation.SdkExport

@SdkExport
enum class HarnessPullRequestState {
    OPEN,
    CLOSED,
    MERGED,
}
