package team.themoment.datagsm.web.domain.student.service.impl

import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import team.themoment.datagsm.common.domain.club.repository.ClubJpaRepository
import team.themoment.datagsm.common.domain.student.dto.request.RejectStudentEditReqDto
import team.themoment.datagsm.common.domain.student.entity.constant.StudentEditStatus
import team.themoment.datagsm.common.domain.student.repository.StudentEditRequestJpaRepository
import team.themoment.datagsm.web.domain.student.service.RejectStudentEditRequestService
import java.time.LocalDateTime

@Service
class RejectStudentEditRequestServiceImpl(
    private val requestRepository: StudentEditRequestJpaRepository,
    private val clubRepository: ClubJpaRepository,
) : RejectStudentEditRequestService {
    @Transactional
    override fun execute(
        requestId: Long,
        reqDto: RejectStudentEditReqDto,
    ) {
        val request = requestRepository.pendingRequest(requestId)
        val clubs = clubRepository.findClubs(request.requestedMajorClubId, request.requestedAutonomousClubId)
        request.majorClubDeleted = clubs.majorDeleted
        request.autonomousClubDeleted = clubs.autonomousDeleted
        request.requestStatus = StudentEditStatus.REJECTED
        request.rejectReason = reqDto.reason.trim()
        request.processedAt = LocalDateTime.now()
    }
}
