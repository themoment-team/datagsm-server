package team.themoment.datagsm.web.domain.student.service.impl

import jakarta.validation.Validator
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import team.themoment.datagsm.common.domain.club.repository.ClubJpaRepository
import team.themoment.datagsm.common.domain.student.dto.request.ApplyStudentEditReqDto
import team.themoment.datagsm.common.domain.student.dto.response.ApplyStudentEditResDto
import team.themoment.datagsm.common.domain.student.entity.StudentEditRequestJpaEntity
import team.themoment.datagsm.common.domain.student.entity.constant.StudentEditField
import team.themoment.datagsm.common.domain.student.repository.StudentEditRequestJpaRepository
import team.themoment.datagsm.web.domain.student.service.ApplyStudentEditRequestService
import team.themoment.datagsm.web.global.security.provider.CurrentUserProvider
import team.themoment.sdk.exception.ExpectedException
import tools.jackson.databind.JsonNode

@Service
class ApplyStudentEditRequestServiceImpl(
    private val currentUserProvider: CurrentUserProvider,
    private val requestRepository: StudentEditRequestJpaRepository,
    private val clubRepository: ClubJpaRepository,
    private val validator: Validator,
) : ApplyStudentEditRequestService {
    @Transactional
    override fun execute(body: JsonNode): ApplyStudentEditResDto {
        val reqDto = parseRequest(body)
        val applicant = currentUserProvider.getCurrentStudent()
        validateStudent(applicant)
        val currentRoom = applicant.dormitoryRoomNumber?.dormitoryRoomNumber
        val changedFields =
            reqDto.fields.filter { field ->
                when (field) {
                    StudentEditField.DORMITORY_ROOM_NUMBER -> reqDto.dormitoryRoomNumber != currentRoom
                    StudentEditField.MAJOR_CLUB -> reqDto.majorClubId != applicant.majorClub?.id
                    StudentEditField.AUTONOMOUS_CLUB -> reqDto.autonomousClubId != applicant.autonomousClub?.id
                }
            }
        if (changedFields.isEmpty()) {
            throw ExpectedException("변경할 내용이 없습니다.", HttpStatus.BAD_REQUEST)
        }

        val majorClubId = reqDto.majorClubId.takeIf { StudentEditField.MAJOR_CLUB in changedFields }
        val autonomousClubId = reqDto.autonomousClubId.takeIf { StudentEditField.AUTONOMOUS_CLUB in changedFields }
        val clubs = clubRepository.findClubs(majorClubId, autonomousClubId)
        if (clubs.unavailable()) {
            throw ExpectedException("신청할 수 없는 동아리입니다.", HttpStatus.BAD_REQUEST)
        }
        val request =
            StudentEditRequestJpaEntity().apply {
                student = applicant
                if (StudentEditField.DORMITORY_ROOM_NUMBER in changedFields) {
                    originalRoomNumber = currentRoom
                    requestedRoomNumber = reqDto.dormitoryRoomNumber
                }
                if (StudentEditField.MAJOR_CLUB in changedFields) {
                    changeMajorClub = true
                    originalMajorClubId = applicant.majorClub?.id
                    originalMajorClubName = applicant.majorClub?.name
                    requestedMajorClubId = reqDto.majorClubId
                    requestedMajorClubName = clubs.major?.name
                }
                if (StudentEditField.AUTONOMOUS_CLUB in changedFields) {
                    changeAutonomousClub = true
                    originalAutonomousClubId = applicant.autonomousClub?.id
                    originalAutonomousClubName = applicant.autonomousClub?.name
                    requestedAutonomousClubId = reqDto.autonomousClubId
                    requestedAutonomousClubName = clubs.autonomous?.name
                }
            }
        val saved = requestRepository.save(request)
        return ApplyStudentEditResDto(checkNotNull(saved.id), saved.requestStatus, saved.requestedAt)
    }

    private fun parseRequest(body: JsonNode): ApplyStudentEditReqDto {
        val selected = body.path("fields")
        if (!selected.isArray) {
            throw ExpectedException("변경할 항목을 선택해야 합니다.", HttpStatus.BAD_REQUEST)
        }
        val fields =
            selected.mapTo(mutableSetOf()) { node ->
                StudentEditField.entries.find { node.isString && it.name == node.asString() }
                    ?: throw ExpectedException("지원하지 않는 변경 항목입니다.", HttpStatus.BAD_REQUEST)
            }
        // 명시적인 null만 소속 해제로 처리한다.
        if (body.propertyNames() != fields.map { it.key }.toSet() + "fields") {
            throw ExpectedException("선택한 항목과 입력한 값이 일치하지 않습니다.", HttpStatus.BAD_REQUEST)
        }
        val room = body.get("dormitoryRoomNumber")
        if (room != null && (!room.isIntegralNumber || !room.canConvertToInt())) {
            throw ExpectedException("기숙사 호실은 정수로 입력해야 합니다.", HttpStatus.BAD_REQUEST)
        }
        val reqDto = ApplyStudentEditReqDto(fields, room?.intValue(), clubId(body, "majorClubId"), clubId(body, "autonomousClubId"))
        validator.validate(reqDto).firstOrNull()?.let {
            throw ExpectedException(it.message, HttpStatus.BAD_REQUEST)
        }
        return reqDto
    }

    private fun clubId(
        body: JsonNode,
        key: String,
    ): Long? {
        val id = body.get(key) ?: return null
        if (id.isNull) return null
        if (!id.isIntegralNumber || !id.canConvertToLong() || id.longValue() <= 0) {
            throw ExpectedException("동아리 ID는 양의 정수로 입력해야 합니다.", HttpStatus.BAD_REQUEST)
        }
        return id.longValue()
    }
}
