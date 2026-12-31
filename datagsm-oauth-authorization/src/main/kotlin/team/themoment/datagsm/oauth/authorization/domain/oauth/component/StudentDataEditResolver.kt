package team.themoment.datagsm.oauth.authorization.domain.oauth.component

import org.springframework.context.ApplicationEventPublisher
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import team.themoment.datagsm.common.domain.account.entity.AccountJpaEntity
import team.themoment.datagsm.common.domain.account.entity.constant.AccountObjectType
import team.themoment.datagsm.common.domain.club.entity.ClubJpaEntity
import team.themoment.datagsm.common.domain.club.repository.ClubJpaRepository
import team.themoment.datagsm.common.domain.event.dto.internal.EventDispatchRequested
import team.themoment.datagsm.common.domain.event.dto.payload.EventChangeItem
import team.themoment.datagsm.common.domain.event.dto.payload.EventChangedData
import team.themoment.datagsm.common.domain.event.dto.payload.StudentEventObject
import team.themoment.datagsm.common.domain.event.entity.constant.EventType
import team.themoment.datagsm.common.domain.oauth.dto.internal.StudentDataEditInput
import team.themoment.datagsm.common.domain.student.entity.DormitoryRoomNumber
import team.themoment.datagsm.common.domain.student.entity.StudentDataEditRequestJpaEntity
import team.themoment.datagsm.common.domain.student.entity.StudentJpaEntity
import team.themoment.datagsm.common.domain.student.entity.StudentNumber
import team.themoment.datagsm.common.domain.student.entity.constant.NO_CLUB_ID
import team.themoment.datagsm.common.domain.student.repository.StudentDataEditRequestJpaRepository
import team.themoment.datagsm.common.domain.student.repository.StudentJpaRepository
import team.themoment.sdk.exception.ExpectedException

/**
 * 로그인할 때 함께 받은 입력값으로 학생 정보 수정 요청을 해소한다.
 */
@Component
class StudentDataEditResolver(
    private val studentJpaRepository: StudentJpaRepository,
    private val clubJpaRepository: ClubJpaRepository,
    private val studentDataEditRequestJpaRepository: StudentDataEditRequestJpaRepository,
    private val applicationEventPublisher: ApplicationEventPublisher,
) {
    // 추가 인증까지 마친 뒤에야 입력 오류를 알게 되면 로그인을 처음부터 다시 해야 하므로, 반영하지 않고 미리 확인한다.
    fun validate(
        account: AccountJpaEntity,
        input: StudentDataEditInput,
    ) {
        val studentId = findStudentId(account) ?: return
        val editRequest = findEditRequest(studentId) ?: return
        validate(studentId, editRequest, input)
    }

    fun resolve(
        account: AccountJpaEntity,
        input: StudentDataEditInput,
    ) {
        val studentId = findStudentId(account) ?: return
        val editRequest = findEditRequest(studentId) ?: return
        validate(studentId, editRequest, input)

        val student =
            studentJpaRepository
                .findById(studentId)
                .orElseThrow { ExpectedException("학생을 찾을 수 없습니다.", HttpStatus.NOT_FOUND) }

        val old = generateStudentEventObject(student)
        applyRequestedFields(student, editRequest, input)
        val new = generateStudentEventObject(student)

        studentDataEditRequestJpaRepository.delete(editRequest)

        applicationEventPublisher.publishEvent(
            EventDispatchRequested(
                EventType.STUDENT_UPDATED,
                EventChangedData(
                    old = listOf(EventChangeItem(0, old)),
                    new = listOf(EventChangeItem(0, new)),
                ),
            ),
        )
    }

    private fun findStudentId(account: AccountJpaEntity): Long? =
        account.objectId.takeIf { account.objectType == AccountObjectType.STUDENT }

    private fun findEditRequest(studentId: Long): StudentDataEditRequestJpaEntity? =
        studentDataEditRequestJpaRepository.findByStudentId(studentId).orElse(null)

    private fun validate(
        studentId: Long,
        editRequest: StudentDataEditRequestJpaEntity,
        input: StudentDataEditInput,
    ) {
        if (!hasAllRequestedFields(editRequest, input)) {
            throw ExpectedException("정보 수정이 필요합니다. 정보를 수정한 후 다시 로그인해주세요.", HttpStatus.UNPROCESSABLE_ENTITY)
        }

        val grade = input.studentGrade
        val classNum = input.studentClass
        val number = input.studentNumber
        if (editRequest.requestStudentNumber &&
            grade != null &&
            classNum != null &&
            number != null &&
            studentJpaRepository.existsByStudentNumberAndNotId(grade, classNum, number, studentId)
        ) {
            throw ExpectedException("이미 존재하는 학번입니다.", HttpStatus.CONFLICT)
        }
        if (editRequest.requestMajorClub) findClub(input.majorClubId, "전공 동아리를 찾을 수 없습니다.")
        if (editRequest.requestAutonomousClub) findClub(input.autonomousClubId, "자율 동아리를 찾을 수 없습니다.")
    }

    private fun hasAllRequestedFields(
        editRequest: StudentDataEditRequestJpaEntity,
        input: StudentDataEditInput,
    ): Boolean {
        if (editRequest.requestStudentNumber &&
            (input.studentGrade == null || input.studentClass == null || input.studentNumber == null)
        ) {
            return false
        }
        if (editRequest.requestDormitoryRoomNumber && input.dormitoryRoomNumber == null) {
            return false
        }
        if (editRequest.requestMajorClub && input.majorClubId == null) {
            return false
        }
        if (editRequest.requestAutonomousClub && input.autonomousClubId == null) {
            return false
        }
        return true
    }

    private fun applyRequestedFields(
        student: StudentJpaEntity,
        editRequest: StudentDataEditRequestJpaEntity,
        input: StudentDataEditInput,
    ) {
        val grade = input.studentGrade
        val classNum = input.studentClass
        val number = input.studentNumber
        if (editRequest.requestStudentNumber && grade != null && classNum != null && number != null) {
            student.studentNumber = StudentNumber(grade, classNum, number)
        }
        if (editRequest.requestDormitoryRoomNumber) {
            student.dormitoryRoomNumber = DormitoryRoomNumber(input.dormitoryRoomNumber)
        }
        if (editRequest.requestMajorClub) {
            student.majorClub = findClub(input.majorClubId, "전공 동아리를 찾을 수 없습니다.")
        }
        if (editRequest.requestAutonomousClub) {
            student.autonomousClub = findClub(input.autonomousClubId, "자율 동아리를 찾을 수 없습니다.")
        }
    }

    private fun findClub(
        clubId: Long?,
        notFoundMessage: String,
    ): ClubJpaEntity? {
        if (clubId == null || clubId == NO_CLUB_ID) return null
        return clubJpaRepository
            .findById(clubId)
            .orElseThrow { ExpectedException(notFoundMessage, HttpStatus.NOT_FOUND) }
    }

    private fun generateStudentEventObject(student: StudentJpaEntity): StudentEventObject =
        StudentEventObject(
            studentId = student.id!!,
            name = student.name,
            email = student.email,
            sex = student.sex.name,
            grade = student.studentNumber?.studentGrade,
            classNum = student.studentNumber?.studentClass,
            number = student.studentNumber?.studentNumber,
            studentNumber = student.studentNumber?.fullStudentNumber,
            major = student.major?.name,
            specialty = student.specialty,
            role = student.role.name,
            dormitoryFloor = student.dormitoryRoomNumber?.dormitoryRoomFloor,
            dormitoryRoom = student.dormitoryRoomNumber?.dormitoryRoomNumber,
            majorClubName = student.majorClub?.name,
            autonomousClubName = student.autonomousClub?.name,
            githubId = student.githubId,
        )
}
