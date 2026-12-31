package team.themoment.datagsm.common.domain.project.entity.constant

import team.themoment.datagsm.ksp.annotation.SdkExport

@SdkExport
enum class ProjectReviewRequestType(
    val value: String,
) {
    CREATION("신규"),
    MODIFICATION("수정"),
    DELETION("삭제"),
}
