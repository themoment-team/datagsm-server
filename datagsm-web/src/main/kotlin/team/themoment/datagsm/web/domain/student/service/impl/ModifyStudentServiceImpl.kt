package team.themoment.datagsm.web.domain.student.service.impl

import org.springframework.context.ApplicationEventPublisher
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import team.themoment.datagsm.common.domain.club.entity.ClubJpaEntity
import team.themoment.datagsm.common.domain.club.repository.ClubJpaRepository
import team.themoment.datagsm.common.domain.event.dto.internal.EventDispatchRequested
import team.themoment.datagsm.common.domain.event.dto.payload.EventChangeItem
import team.themoment.datagsm.common.domain.event.dto.payload.EventChangedData
import team.themoment.datagsm.common.domain.event.dto.payload.StudentEventObject
import team.themoment.datagsm.common.domain.event.entity.constant.EventType
import team.themoment.datagsm.common.domain.student.dto.request.UpdateStudentReqDto
import team.themoment.datagsm.common.domain.student.dto.response.StudentResDto
import team.themoment.datagsm.common.domain.student.entity.DormitoryRoomNumber
import team.themoment.datagsm.common.domain.student.entity.StudentEditRequestJpaEntity
import team.themoment.datagsm.common.domain.student.entity.StudentJpaEntity
import team.themoment.datagsm.common.domain.student.entity.StudentNumber
import team.themoment.datagsm.common.domain.student.entity.constant.Major
import team.themoment.datagsm.common.domain.student.entity.constant.StudentRole
import team.themoment.datagsm.common.domain.student.repository.StudentJpaRepository
import team.themoment.datagsm.web.domain.student.service.ModifyStudentService
import team.themoment.sdk.exception.ExpectedException

@Service
class ModifyStudentServiceImpl(
    private val studentJpaRepository: StudentJpaRepository,
    private val clubJpaRepository: ClubJpaRepository,
    private val applicationEventPublisher: ApplicationEventPublisher,
) : ModifyStudentService {
    @Transactional
    override fun execute(
        studentId: Long,
        reqDto: UpdateStudentReqDto,
    ): StudentResDto {
        val student =
            studentJpaRepository
                .findById(studentId)
                .orElseThrow { ExpectedException("학생을 찾을 수 없습니다.", HttpStatus.NOT_FOUND) }
        if (student.role == StudentRole.GRADUATE || student.role == StudentRole.WITHDRAWN) {
            throw ExpectedException("졸업생이나 자퇴생은 수정 API를 사용할 수 없습니다.", HttpStatus.BAD_REQUEST)
        }
        if (studentJpaRepository.existsByStudentEmailAndNotId(reqDto.email, studentId)) {
            throw ExpectedException("이미 존재하는 이메일입니다.", HttpStatus.CONFLICT)
        }
        if (studentJpaRepository.existsByStudentNumberAndNotId(
                reqDto.grade,
                reqDto.classNum,
                reqDto.number,
                studentId,
            )
        ) {
            throw ExpectedException(
                "이미 존재하는 학번입니다.",
                HttpStatus.CONFLICT,
            )
        }
        val major =
            Major.fromClassNum(reqDto.classNum)
                ?: throw ExpectedException("유효하지 않은 학급 번호입니다.", HttpStatus.BAD_REQUEST)
        if (reqDto.role == StudentRole.GRADUATE || reqDto.role == StudentRole.WITHDRAWN) {
            throw ExpectedException(
                "졸업생이나 자퇴생으로의 role 변경은 전용 API를 사용해야 합니다.",
                HttpStatus.BAD_REQUEST,
            )
        }
        val old = generateStudentEventObject(student)
        student.name = reqDto.name
        student.sex = reqDto.sex
        student.email = reqDto.email
        student.studentNumber = StudentNumber(reqDto.grade, reqDto.classNum, reqDto.number)
        student.major = major
        student.specialty = reqDto.specialty
        student.githubId = reqDto.githubId
        student.role = reqDto.role
        val clubIds = listOfNotNull(reqDto.majorClubId, reqDto.autonomousClubId)
        val clubs =
            if (clubIds.isNotEmpty()) {
                clubJpaRepository.findAllById(clubIds).associateBy { it.id }
            } else {
                emptyMap()
            }
        val majorClub =
            reqDto.majorClubId?.let { clubId ->
                clubs[clubId] ?: throw ExpectedException("전공 동아리를 찾을 수 없습니다.", HttpStatus.NOT_FOUND)
            }
        val autonomousClub =
            reqDto.autonomousClubId?.let { clubId ->
                clubs[clubId] ?: throw ExpectedException("자율 동아리를 찾을 수 없습니다.", HttpStatus.NOT_FOUND)
            }
        return updateAssignments(student, old, reqDto.dormitoryRoomNumber, majorClub, autonomousClub)
    }

    @Transactional
    override fun applyEdit(
        request: StudentEditRequestJpaEntity,
        majorClub: ClubJpaEntity?,
        autonomousClub: ClubJpaEntity?,
    ): StudentResDto {
        val student = request.student
        val room = request.requestedRoomNumber ?: student.dormitoryRoomNumber?.dormitoryRoomNumber
        val major = if (request.changeMajorClub) majorClub else student.majorClub
        val autonomous = if (request.changeAutonomousClub) autonomousClub else student.autonomousClub
        if (room == student.dormitoryRoomNumber?.dormitoryRoomNumber &&
            major?.id == student.majorClub?.id &&
            autonomous?.id == student.autonomousClub?.id
        ) {
            return StudentResDto.from(student)
        }
        return updateAssignments(student, generateStudentEventObject(student), room, major, autonomous)
    }

    private fun updateAssignments(
        student: StudentJpaEntity,
        old: StudentEventObject,
        room: Int?,
        majorClub: ClubJpaEntity?,
        autonomousClub: ClubJpaEntity?,
    ): StudentResDto {
        listOfNotNull(student.majorClub, student.autonomousClub).forEach { club ->
            if (club.id != majorClub?.id && club.id != autonomousClub?.id && club.leader?.id == student.id) {
                club.leader = null
            }
        }
        student.dormitoryRoomNumber = DormitoryRoomNumber(room)
        student.majorClub = majorClub
        student.autonomousClub = autonomousClub
        val new = generateStudentEventObject(student)
        applicationEventPublisher.publishEvent(
            EventDispatchRequested(
                EventType.STUDENT_UPDATED,
                EventChangedData(
                    old = listOf(EventChangeItem(0, old)),
                    new = listOf(EventChangeItem(0, new)),
                ),
            ),
        )

        return StudentResDto.from(student)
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
