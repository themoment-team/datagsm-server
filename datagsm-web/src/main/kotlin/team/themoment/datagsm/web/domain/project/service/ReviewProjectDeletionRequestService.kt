package team.themoment.datagsm.web.domain.project.service

import team.themoment.datagsm.common.domain.project.dto.request.RejectProjectRequestReqDto
import team.themoment.datagsm.common.domain.project.dto.response.ProjectDeletionRequestResDto

interface ReviewProjectDeletionRequestService {
    fun accept(requestId: Long): ProjectDeletionRequestResDto

    fun reject(
        requestId: Long,
        reqDto: RejectProjectRequestReqDto,
    ): ProjectDeletionRequestResDto
}
