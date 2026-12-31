package team.themoment.datagsm.web.domain.student.service.impl

import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import team.themoment.datagsm.common.domain.club.repository.ClubJpaRepository
import team.themoment.datagsm.common.domain.student.dto.request.QueryStudentEditRequestReqDto
import team.themoment.datagsm.common.domain.student.dto.response.StudentEditRequestListResDto
import team.themoment.datagsm.common.domain.student.dto.response.StudentEditRequestResDto
import team.themoment.datagsm.common.domain.student.entity.constant.StudentEditStatus
import team.themoment.datagsm.common.domain.student.repository.StudentEditRequestJpaRepository
import team.themoment.datagsm.web.domain.student.mapper.toDetail
import team.themoment.datagsm.web.domain.student.service.QueryStudentEditRequestService

@Service
class QueryStudentEditRequestServiceImpl(
    private val requestRepository: StudentEditRequestJpaRepository,
    private val clubRepository: ClubJpaRepository,
) : QueryStudentEditRequestService {
    @Transactional(readOnly = true)
    override fun execute(queryReq: QueryStudentEditRequestReqDto): StudentEditRequestListResDto {
        val page = requestRepository.search(queryReq, PageRequest.of(queryReq.page, queryReq.size))
        return StudentEditRequestListResDto(page.totalPages, page.totalElements, page.content)
    }

    @Transactional(readOnly = true)
    override fun executeById(requestId: Long): StudentEditRequestResDto {
        val request = requestRepository.findById(requestId).orElseThrow { notFound() }
        if (request.requestStatus != StudentEditStatus.PENDING) {
            return request.toDetail(request.majorClubDeleted, request.autonomousClubDeleted)
        }
        val clubs = clubRepository.findClubs(request.requestedMajorClubId, request.requestedAutonomousClubId)
        return request.toDetail(clubs.majorDeleted, clubs.autonomousDeleted)
    }
}
