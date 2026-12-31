package team.themoment.datagsm.web.domain.student.service.impl

import org.springframework.context.ApplicationEventPublisher
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import team.themoment.datagsm.common.domain.club.repository.ClubJpaRepository
import team.themoment.datagsm.common.domain.event.dto.internal.EventDispatchRequested
import team.themoment.datagsm.common.domain.student.dto.response.StudentResDto
import team.themoment.datagsm.common.domain.student.entity.constant.StudentEditStatus
import team.themoment.datagsm.common.domain.student.repository.StudentEditRequestJpaRepository
import team.themoment.datagsm.web.domain.student.service.AcceptStudentEditRequestService
import team.themoment.datagsm.web.domain.student.service.ModifyStudentService
import team.themoment.sdk.exception.ExpectedException
import java.time.LocalDateTime

@Service
class AcceptStudentEditRequestServiceImpl(
    private val requestRepository: StudentEditRequestJpaRepository,
    private val clubRepository: ClubJpaRepository,
    private val modifyStudentService: ModifyStudentService,
    private val applicationEventPublisher: ApplicationEventPublisher,
) : AcceptStudentEditRequestService {
    @Transactional
    override fun execute(requestId: Long): StudentResDto {
        val request = requestRepository.pendingRequest(requestId)
        validateStudent(request.student)
        val clubs = clubRepository.findClubs(request.requestedMajorClubId, request.requestedAutonomousClubId)
        if (clubs.unavailable()) {
            throw ExpectedException("신청한 동아리에 배정할 수 없습니다.", HttpStatus.CONFLICT)
        }
        val event: EventDispatchRequested? = modifyStudentService.applyEdit(request, clubs.major, clubs.autonomous)
        request.requestStatus = StudentEditStatus.ACCEPTED
        request.processedAt = LocalDateTime.now()
        event?.let { applicationEventPublisher.publishEvent(it) }
        return StudentResDto.from(request.student)
    }
}
