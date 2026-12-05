package team.themoment.datagsm.web.domain.project.mapper

import team.themoment.datagsm.common.domain.project.dto.response.ProjectDeletionRequestResDto
import team.themoment.datagsm.common.domain.project.entity.ProjectDeletionRequestJpaEntity

internal fun ProjectDeletionRequestJpaEntity.toResDto(): ProjectDeletionRequestResDto =
    ProjectDeletionRequestResDto(
        id = requireNotNull(id),
        projectId = projectId,
        projectName = projectName,
        requestedById = requestedById,
        requestStatus = requestStatus,
        requestedAt = requestedAt,
        processedAt = processedAt,
        rejectReason = rejectReason,
    )
