package team.themoment.datagsm.web.domain.student.service.impl

import org.springframework.data.domain.PageRequest
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import team.themoment.datagsm.common.domain.club.entity.ClubJpaEntity
import team.themoment.datagsm.common.domain.club.entity.constant.ClubStatus
import team.themoment.datagsm.common.domain.club.entity.constant.ClubType
import team.themoment.datagsm.common.domain.club.repository.ClubJpaRepository
import team.themoment.datagsm.common.domain.student.dto.request.ApplyStudentEditReqDto
import team.themoment.datagsm.common.domain.student.dto.request.QueryStudentEditRequestReqDto
import team.themoment.datagsm.common.domain.student.dto.request.RejectStudentEditReqDto
import team.themoment.datagsm.common.domain.student.dto.response.ApplyStudentEditResDto
import team.themoment.datagsm.common.domain.student.dto.response.StudentEditRequestListResDto
import team.themoment.datagsm.common.domain.student.dto.response.StudentEditRequestResDto
import team.themoment.datagsm.common.domain.student.dto.response.StudentResDto
import team.themoment.datagsm.common.domain.student.entity.StudentEditRequestJpaEntity
import team.themoment.datagsm.common.domain.student.entity.StudentJpaEntity
import team.themoment.datagsm.common.domain.student.entity.constant.StudentEditField
import team.themoment.datagsm.common.domain.student.entity.constant.StudentEditStatus
import team.themoment.datagsm.common.domain.student.entity.constant.StudentRole
import team.themoment.datagsm.common.domain.student.repository.StudentEditRequestJpaRepository
import team.themoment.datagsm.web.domain.student.mapper.toDetail
import team.themoment.datagsm.web.domain.student.service.ModifyStudentService
import team.themoment.datagsm.web.domain.student.service.StudentEditRequestService
import team.themoment.datagsm.web.global.security.provider.CurrentUserProvider
import team.themoment.sdk.exception.ExpectedException
import tools.jackson.databind.JsonNode
import java.time.LocalDateTime

@Service
class StudentEditRequestServiceImpl(
    private val currentUserProvider: CurrentUserProvider,
    private val requestRepository: StudentEditRequestJpaRepository,
    private val clubRepository: ClubJpaRepository,
    private val modifyStudentService: ModifyStudentService,
) : StudentEditRequestService {
    @Transactional
    override fun apply(body: JsonNode): ApplyStudentEditResDto {
        val reqDto = parseRequest(body)
        val applicant = currentUserProvider.getCurrentStudent()
        validateStudent(applicant)
        val currentRoom = applicant.dormitoryRoomNumber?.dormitoryRoomNumber
        val changed =
            reqDto.fields.any { field ->
                when (field) {
                    StudentEditField.DORMITORY_ROOM_NUMBER -> reqDto.dormitoryRoomNumber != currentRoom
                    StudentEditField.MAJOR_CLUB -> reqDto.majorClubId != applicant.majorClub?.id
                    StudentEditField.AUTONOMOUS_CLUB -> reqDto.autonomousClubId != applicant.autonomousClub?.id
                }
            }
        if (!changed) {
            throw ExpectedException("변경할 내용이 없습니다.", HttpStatus.BAD_REQUEST)
        }

        val clubs = findClubs(reqDto.majorClubId, reqDto.autonomousClubId)
        if (clubs.unavailable()) {
            throw ExpectedException("신청할 수 없는 동아리입니다.", HttpStatus.BAD_REQUEST)
        }
        val request =
            StudentEditRequestJpaEntity().apply {
                student = applicant
                requestedRoomNumber = reqDto.dormitoryRoomNumber
                if (requestedRoomNumber != null) originalRoomNumber = currentRoom
                if (StudentEditField.MAJOR_CLUB in reqDto.fields) {
                    changeMajorClub = true
                    originalMajorClubId = applicant.majorClub?.id
                    originalMajorClubName = applicant.majorClub?.name
                    requestedMajorClubId = reqDto.majorClubId
                    requestedMajorClubName = clubs.major?.name
                }
                if (StudentEditField.AUTONOMOUS_CLUB in reqDto.fields) {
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

    @Transactional(readOnly = true)
    override fun search(queryReq: QueryStudentEditRequestReqDto): StudentEditRequestListResDto {
        val page = requestRepository.search(queryReq, PageRequest.of(queryReq.page, queryReq.size))
        return StudentEditRequestListResDto(page.totalPages, page.totalElements, page.content)
    }

    @Transactional(readOnly = true)
    override fun get(requestId: Long): StudentEditRequestResDto {
        val request = requestRepository.findById(requestId).orElseThrow { notFound() }
        if (request.requestStatus != StudentEditStatus.PENDING) {
            return request.toDetail(request.majorClubDeleted, request.autonomousClubDeleted)
        }
        val clubs = findClubs(request.requestedMajorClubId, request.requestedAutonomousClubId)
        return request.toDetail(clubs.majorDeleted, clubs.autonomousDeleted)
    }

    @Transactional
    override fun accept(requestId: Long): StudentResDto {
        val request = pendingRequest(requestId)
        validateStudent(request.student)
        val clubs = findClubs(request.requestedMajorClubId, request.requestedAutonomousClubId)
        if (clubs.unavailable()) {
            throw ExpectedException("신청한 동아리에 배정할 수 없습니다.", HttpStatus.CONFLICT)
        }
        val student = modifyStudentService.applyEdit(request, clubs.major, clubs.autonomous)
        request.requestStatus = StudentEditStatus.ACCEPTED
        request.processedAt = LocalDateTime.now()
        return student
    }

    @Transactional
    override fun reject(
        requestId: Long,
        reqDto: RejectStudentEditReqDto,
    ) {
        val request = pendingRequest(requestId)
        val clubs = findClubs(request.requestedMajorClubId, request.requestedAutonomousClubId)
        request.majorClubDeleted = clubs.majorDeleted
        request.autonomousClubDeleted = clubs.autonomousDeleted
        request.requestStatus = StudentEditStatus.REJECTED
        request.rejectReason = reqDto.reason.trim()
        request.processedAt = LocalDateTime.now()
    }

    private fun parseRequest(body: JsonNode): ApplyStudentEditReqDto {
        val selected = body.path("fields")
        if (!selected.isArray || selected.isEmpty) {
            throw ExpectedException("변경할 항목을 선택해야 합니다.", HttpStatus.BAD_REQUEST)
        }
        val fields =
            selected.mapTo(mutableSetOf()) { node ->
                StudentEditField.entries.find { it.name == node.asString() }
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
        val roomNumber = room?.intValue()
        if (roomNumber != null && roomNumber !in 201..518) {
            throw ExpectedException("기숙사 호실은 201부터 518까지 입력해야 합니다.", HttpStatus.BAD_REQUEST)
        }
        return ApplyStudentEditReqDto(fields, roomNumber, clubId(body, "majorClubId"), clubId(body, "autonomousClubId"))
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

    private fun pendingRequest(requestId: Long): StudentEditRequestJpaEntity {
        val request = requestRepository.findByIdForUpdate(requestId) ?: throw notFound()
        if (request.requestStatus != StudentEditStatus.PENDING) {
            throw ExpectedException("이미 처리된 신청입니다.", HttpStatus.CONFLICT)
        }
        return request
    }

    private fun notFound() = ExpectedException("신청 내역을 찾을 수 없습니다.", HttpStatus.NOT_FOUND)

    private fun validateStudent(student: StudentJpaEntity) {
        if (student.role == StudentRole.GRADUATE || student.role == StudentRole.WITHDRAWN) {
            throw ExpectedException("재학생만 정보를 변경할 수 있습니다.", HttpStatus.BAD_REQUEST)
        }
    }

    private fun findClubs(
        majorId: Long?,
        autonomousId: Long?,
    ): RequestedClubs {
        val ids = listOfNotNull(majorId, autonomousId)
        val clubs = if (ids.isEmpty()) emptyMap() else clubRepository.findAllById(ids).associateBy { it.id }
        val major = clubs[majorId]?.takeIf { it.status == ClubStatus.ACTIVE }
        val autonomous = clubs[autonomousId]?.takeIf { it.status == ClubStatus.ACTIVE }
        return RequestedClubs(
            major = major,
            autonomous = autonomous,
            majorDeleted = majorId != null && major == null,
            autonomousDeleted = autonomousId != null && autonomous == null,
        )
    }

    private class RequestedClubs(
        val major: ClubJpaEntity?,
        val autonomous: ClubJpaEntity?,
        val majorDeleted: Boolean,
        val autonomousDeleted: Boolean,
    ) {
        fun unavailable(): Boolean =
            majorDeleted ||
                autonomousDeleted ||
                (major != null && major.type != ClubType.MAJOR_CLUB) ||
                (autonomous != null && autonomous.type != ClubType.AUTONOMOUS_CLUB)
    }
}
