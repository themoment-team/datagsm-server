package team.themoment.datagsm.common.domain.harness.constant

import team.themoment.datagsm.ksp.annotation.SdkExport

@SdkExport
enum class HarnessSyncRunState {
    // 대기 중이거나 실행 중
    IN_PROGRESS,
    SUCCEEDED,

    // 실패, 취소, 시간 초과 등 성공하지 못하고 끝난 경우
    FAILED,
}
