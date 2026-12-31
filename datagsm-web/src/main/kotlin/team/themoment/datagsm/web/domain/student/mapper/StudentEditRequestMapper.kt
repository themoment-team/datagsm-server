package team.themoment.datagsm.web.domain.student.mapper

import team.themoment.datagsm.common.domain.student.dto.response.StudentEditApplicantResDto
import team.themoment.datagsm.common.domain.student.dto.response.StudentEditChangeResDto
import team.themoment.datagsm.common.domain.student.dto.response.StudentEditClubResDto
import team.themoment.datagsm.common.domain.student.dto.response.StudentEditRequestResDto
import team.themoment.datagsm.common.domain.student.entity.StudentEditRequestJpaEntity
import team.themoment.datagsm.common.domain.student.entity.constant.StudentEditField
import team.themoment.datagsm.common.domain.student.entity.constant.StudentEditStatus

internal fun StudentEditRequestJpaEntity.toDetail(
    majorDeleted: Boolean,
    autonomousDeleted: Boolean,
): StudentEditRequestResDto {
    val pending = requestStatus == StudentEditStatus.PENDING
    val changes =
        buildList<StudentEditChangeResDto<*>> {
            requestedRoomNumber?.let { room ->
                val current = if (pending) student.dormitoryRoomNumber?.dormitoryRoomNumber else originalRoomNumber
                add(StudentEditChangeResDto(StudentEditField.DORMITORY_ROOM_NUMBER, current, room))
            }
            if (changeMajorClub) {
                val current =
                    if (pending) {
                        club(student.majorClub?.id, student.majorClub?.name)
                    } else {
                        club(originalMajorClubId, originalMajorClubName)
                    }
                add(
                    StudentEditChangeResDto(
                        StudentEditField.MAJOR_CLUB,
                        current,
                        club(requestedMajorClubId, requestedMajorClubName),
                        majorDeleted,
                    ),
                )
            }
            if (changeAutonomousClub) {
                val current =
                    if (pending) {
                        club(student.autonomousClub?.id, student.autonomousClub?.name)
                    } else {
                        club(originalAutonomousClubId, originalAutonomousClubName)
                    }
                add(
                    StudentEditChangeResDto(
                        StudentEditField.AUTONOMOUS_CLUB,
                        current,
                        club(requestedAutonomousClubId, requestedAutonomousClubName),
                        autonomousDeleted,
                    ),
                )
            }
        }
    return StudentEditRequestResDto(
        id = checkNotNull(id),
        requestedBy = StudentEditApplicantResDto(student.studentNumber?.fullStudentNumber, student.name, student.major, student.email),
        requestedAt = requestedAt,
        requestStatus = requestStatus,
        changes = changes,
        processedAt = processedAt,
        rejectReason = rejectReason,
    )
}

private fun club(
    id: Long?,
    name: String?,
): StudentEditClubResDto? = id?.let { StudentEditClubResDto(it, checkNotNull(name)) }
