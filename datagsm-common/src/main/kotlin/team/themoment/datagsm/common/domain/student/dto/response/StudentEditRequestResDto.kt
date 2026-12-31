package team.themoment.datagsm.common.domain.student.dto.response

import io.swagger.v3.oas.annotations.media.Schema
import team.themoment.datagsm.common.domain.student.entity.constant.Major
import team.themoment.datagsm.common.domain.student.entity.constant.StudentEditField
import team.themoment.datagsm.common.domain.student.entity.constant.StudentEditStatus
import team.themoment.datagsm.ksp.annotation.SdkExport
import java.time.LocalDateTime

@SdkExport
data class ApplyStudentEditResDto(
    @field:Schema(description = "신청 ID")
    val id: Long,
    @field:Schema(description = "신청 상태")
    val requestStatus: StudentEditStatus,
    @field:Schema(description = "신청 일시")
    val requestedAt: LocalDateTime,
)

@SdkExport
data class StudentEditRequestListResDto(
    @field:Schema(description = "전체 페이지 수")
    val totalPages: Int,
    @field:Schema(description = "전체 신청 수")
    val totalElements: Long,
    @field:Schema(description = "신청 목록")
    val requests: List<StudentEditSummaryResDto>,
)

@SdkExport
data class StudentEditSummaryResDto(
    @field:Schema(description = "신청 ID")
    val id: Long,
    @field:Schema(description = "신청자")
    val requestedBy: StudentEditApplicantSummaryResDto,
    @field:Schema(description = "변경 항목")
    val fields: List<StudentEditField>,
    @field:Schema(description = "신청 일시")
    val requestedAt: LocalDateTime,
    @field:Schema(description = "신청 상태")
    val requestStatus: StudentEditStatus,
)

@SdkExport
data class StudentEditApplicantSummaryResDto(
    @field:Schema(description = "학번")
    val studentNumber: Int?,
    @field:Schema(description = "이름")
    val name: String,
)

@SdkExport
data class StudentEditRequestResDto(
    @field:Schema(description = "신청 ID")
    val id: Long,
    @field:Schema(description = "신청자")
    val requestedBy: StudentEditApplicantResDto,
    @field:Schema(description = "신청 일시")
    val requestedAt: LocalDateTime,
    @field:Schema(description = "신청 상태")
    val requestStatus: StudentEditStatus,
    @field:Schema(description = "항목별 변경 내용")
    val changes: List<StudentEditChangeResDto<*>>,
    @field:Schema(description = "처리 일시")
    val processedAt: LocalDateTime?,
    @field:Schema(description = "거절 사유")
    val rejectReason: String?,
)

@SdkExport
data class StudentEditApplicantResDto(
    @field:Schema(description = "학번")
    val studentNumber: Int?,
    @field:Schema(description = "이름")
    val name: String,
    @field:Schema(description = "학과")
    val major: Major?,
    @field:Schema(description = "이메일")
    val email: String,
)

@SdkExport
data class StudentEditChangeResDto<T>(
    @field:Schema(description = "변경 항목")
    val field: StudentEditField,
    @field:Schema(description = "대기 중에는 현재 값, 처리 후에는 신청 당시 값", oneOf = [Int::class, StudentEditClubResDto::class])
    val currentValue: T?,
    @field:Schema(description = "신청 값 (null이면 소속 해제)", oneOf = [Int::class, StudentEditClubResDto::class])
    val requestedValue: T?,
    @field:Schema(description = "신청한 동아리 삭제 여부")
    val requestedClubDeleted: Boolean = false,
)

@SdkExport
data class StudentEditClubResDto(
    @field:Schema(description = "동아리 ID")
    val id: Long,
    @field:Schema(description = "동아리 이름")
    val name: String,
)
