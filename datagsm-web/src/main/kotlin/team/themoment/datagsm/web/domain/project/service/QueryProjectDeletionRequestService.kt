package team.themoment.datagsm.web.domain.project.service

import team.themoment.datagsm.common.domain.project.dto.request.QueryProjectEditRequestReqDto
import team.themoment.datagsm.common.domain.project.dto.response.ProjectDeletionRequestListResDto
import team.themoment.datagsm.common.domain.project.dto.response.ProjectDeletionRequestResDto

interface QueryProjectDeletionRequestService {
    fun execute(queryReq: QueryProjectEditRequestReqDto): ProjectDeletionRequestListResDto

    fun executeById(requestId: Long): ProjectDeletionRequestResDto
}
