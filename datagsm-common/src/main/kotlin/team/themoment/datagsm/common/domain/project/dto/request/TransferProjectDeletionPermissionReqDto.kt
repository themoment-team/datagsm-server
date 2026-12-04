package team.themoment.datagsm.common.domain.project.dto.request

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.Positive

data class TransferProjectDeletionPermissionReqDto(
    @field:Positive
    @param:Schema(description = "삭제 신청 권한을 받을 참여자 또는 최초 등록자의 학생 ID", example = "2")
    val studentId: Long,
)
