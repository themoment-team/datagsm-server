package team.themoment.datagsm.web.domain.project.service.impl

import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import team.themoment.datagsm.common.domain.project.dto.request.QueryProjectReviewRequestReqDto
import team.themoment.datagsm.common.domain.project.dto.response.ProjectReviewRequestListResDto
import team.themoment.datagsm.common.domain.project.dto.response.ProjectReviewRequestResDto
import team.themoment.datagsm.common.domain.project.repository.custom.ProjectReviewRequestQueryRepository
import team.themoment.datagsm.web.domain.project.service.QueryProjectReviewRequestService
import team.themoment.datagsm.web.global.storage.ProjectIconStorage

@Service
class QueryProjectReviewRequestServiceImpl(
    private val projectReviewRequestQueryRepository: ProjectReviewRequestQueryRepository,
    private val projectIconStorage: ProjectIconStorage,
) : QueryProjectReviewRequestService {
    @Transactional(readOnly = true)
    override fun execute(queryReq: QueryProjectReviewRequestReqDto): ProjectReviewRequestListResDto {
        val requestPage =
            projectReviewRequestQueryRepository.searchReviewRequestWithPaging(
                requestStatus = queryReq.requestStatus,
                type = queryReq.type,
                projectName = queryReq.projectName?.trim()?.ifEmpty { null },
                pageable = PageRequest.of(queryReq.page, queryReq.size),
            )

        return ProjectReviewRequestListResDto(
            totalPages = requestPage.totalPages,
            totalElements = requestPage.totalElements,
            requests =
                requestPage.content.map {
                    ProjectReviewRequestResDto(
                        id = it.id,
                        type = it.type,
                        projectName = it.projectName,
                        iconUrl = projectIconStorage.toIconUrl(it.iconKey),
                        requestedBy = it.requestedBy,
                        requestedAt = it.requestedAt,
                        requestStatus = it.requestStatus,
                    )
                },
        )
    }
}
