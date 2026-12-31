package team.themoment.datagsm.web.domain.project.service

import team.themoment.datagsm.common.domain.project.dto.request.QueryProjectReviewRequestReqDto
import team.themoment.datagsm.common.domain.project.dto.response.ProjectReviewRequestListResDto

interface QueryProjectReviewRequestService {
    fun execute(queryReq: QueryProjectReviewRequestReqDto): ProjectReviewRequestListResDto
}
