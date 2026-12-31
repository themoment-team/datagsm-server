package team.themoment.datagsm.common.domain.student.dto.request

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotEmpty
import team.themoment.datagsm.common.domain.student.entity.constant.StudentEditField

data class ApplyStudentEditReqDto(
    @field:NotEmpty(message = "변경할 항목을 선택해야 합니다.")
    @param:Schema(description = "변경할 항목 목록")
    val fields: Set<StudentEditField>,
    @field:Min(201, message = "기숙사 호실은 201부터 518까지 입력해야 합니다.")
    @field:Max(518, message = "기숙사 호실은 201부터 518까지 입력해야 합니다.")
    @param:Schema(description = "변경할 기숙사 호실")
    val dormitoryRoomNumber: Int? = null,
    @param:Schema(description = "전공동아리 ID (null이면 소속 해제)", nullable = true)
    val majorClubId: Long? = null,
    @param:Schema(description = "자율동아리 ID (null이면 소속 해제)", nullable = true)
    val autonomousClubId: Long? = null,
)
