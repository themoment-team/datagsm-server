package team.themoment.datagsm.web.domain.project.service.impl

import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import team.themoment.datagsm.common.domain.project.dto.request.QueryProjectEditRequestReqDto
import team.themoment.datagsm.common.domain.project.dto.response.ProjectDeletionRequestListResDto
import team.themoment.datagsm.common.domain.project.dto.response.ProjectDeletionRequestResDto
import team.themoment.datagsm.common.domain.project.repository.ProjectDeletionRequestJpaRepository
import team.themoment.datagsm.common.domain.student.repository.StudentJpaRepository
import team.themoment.datagsm.web.domain.project.mapper.toResDto
import team.themoment.datagsm.web.domain.project.service.QueryProjectDeletionRequestService
import team.themoment.sdk.exception.ExpectedException

@Service
class QueryProjectDeletionRequestServiceImpl(
    private val projectDeletionRequestJpaRepository: ProjectDeletionRequestJpaRepository,
    private val studentJpaRepository: StudentJpaRepository,
) : QueryProjectDeletionRequestService {
    @Transactional(readOnly = true)
    override fun execute(queryReq: QueryProjectEditRequestReqDto): ProjectDeletionRequestListResDto {
        val pageable = PageRequest.of(queryReq.page, queryReq.size, Sort.by(Sort.Direction.DESC, "id"))
        val requests =
            queryReq.requestStatus?.let { projectDeletionRequestJpaRepository.findAllByRequestStatus(it, pageable) }
                ?: projectDeletionRequestJpaRepository.findAll(pageable)
        val requesterIds = requests.content.map { it.requestedById }.distinct()
        val requesters =
            if (requesterIds.isEmpty()) {
                emptyMap()
            } else {
                studentJpaRepository.findParticipantInfosByIdIn(requesterIds).associateBy { it.id }
            }

        return ProjectDeletionRequestListResDto(
            totalPages = requests.totalPages,
            totalElements = requests.totalElements,
            requests = requests.content.map { it.toResDto(requesters[it.requestedById]) },
        )
    }

    @Transactional(readOnly = true)
    override fun executeById(requestId: Long): ProjectDeletionRequestResDto {
        val request =
            projectDeletionRequestJpaRepository
                .findById(requestId)
                .orElseThrow { ExpectedException("삭제 신청을 찾을 수 없습니다.", HttpStatus.NOT_FOUND) }
        val requester = studentJpaRepository.findParticipantInfosByIdIn(listOf(request.requestedById)).firstOrNull()

        return request.toResDto(requester)
    }
}
