package team.themoment.datagsm.common.domain.project.repository.custom

import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import team.themoment.datagsm.common.domain.project.dto.internal.ProjectReviewRequestSummaryDto
import team.themoment.datagsm.common.domain.project.entity.constant.ProjectRequestStatus
import team.themoment.datagsm.common.domain.project.entity.constant.ProjectReviewRequestType

interface ProjectReviewRequestQueryRepository {
    fun searchReviewRequestWithPaging(
        requestStatus: ProjectRequestStatus?,
        type: ProjectReviewRequestType?,
        projectName: String?,
        pageable: Pageable,
    ): Page<ProjectReviewRequestSummaryDto>
}
