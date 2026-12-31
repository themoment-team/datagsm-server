package team.themoment.datagsm.web.domain.project.service.impl

import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import team.themoment.datagsm.common.domain.project.dto.request.RejectProjectRequestReqDto
import team.themoment.datagsm.common.domain.project.dto.response.ProjectDeletionRequestResDto
import team.themoment.datagsm.common.domain.project.entity.ProjectDeletionRequestJpaEntity
import team.themoment.datagsm.common.domain.project.entity.constant.ProjectRequestStatus
import team.themoment.datagsm.common.domain.project.repository.ProjectDeletionRequestJpaRepository
import team.themoment.datagsm.common.domain.student.repository.StudentJpaRepository
import team.themoment.datagsm.web.domain.project.mapper.toResDto
import team.themoment.datagsm.web.domain.project.service.DeleteProjectService
import team.themoment.datagsm.web.domain.project.service.ReviewProjectDeletionRequestService
import team.themoment.sdk.exception.ExpectedException

@Service
class ReviewProjectDeletionRequestServiceImpl(
    private val projectDeletionRequestJpaRepository: ProjectDeletionRequestJpaRepository,
    private val deleteProjectService: DeleteProjectService,
    private val studentJpaRepository: StudentJpaRepository,
) : ReviewProjectDeletionRequestService {
    @Transactional
    override fun accept(requestId: Long): ProjectDeletionRequestResDto {
        val request = getPendingRequestForUpdate(requestId)
        deleteProjectService.execute(request.projectId, requestId)
        request.accept()
        return toResDto(request)
    }

    @Transactional
    override fun reject(
        requestId: Long,
        reqDto: RejectProjectRequestReqDto,
    ): ProjectDeletionRequestResDto {
        val request = getPendingRequestForUpdate(requestId)
        request.reject(reqDto.reason)
        return toResDto(request)
    }

    private fun toResDto(request: ProjectDeletionRequestJpaEntity): ProjectDeletionRequestResDto =
        request.toResDto(studentJpaRepository.findParticipantInfosByIdIn(listOf(request.requestedById)).firstOrNull())

    private fun getPendingRequestForUpdate(requestId: Long): ProjectDeletionRequestJpaEntity {
        val request =
            projectDeletionRequestJpaRepository.findByIdForUpdate(requestId)
                ?: throw ExpectedException("삭제 신청을 찾을 수 없습니다.", HttpStatus.NOT_FOUND)

        if (request.requestStatus != ProjectRequestStatus.PENDING) {
            throw ExpectedException("이미 처리된 삭제 신청입니다.", HttpStatus.CONFLICT)
        }
        return request
    }
}
