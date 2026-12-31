package team.themoment.datagsm.web.domain.project.mapper

import team.themoment.datagsm.common.domain.project.dto.response.ProjectDeletionRequestResDto
import team.themoment.datagsm.common.domain.project.entity.ProjectDeletionRequestJpaEntity
import team.themoment.datagsm.common.domain.student.dto.internal.ParticipantInfoDto

internal fun ProjectDeletionRequestJpaEntity.toResDto(requestedBy: ParticipantInfoDto?): ProjectDeletionRequestResDto =
    ProjectDeletionRequestResDto(
        id = requireNotNull(id),
        projectId = projectId,
        projectName = projectName,
        requestedById = requestedById,
        requestedBy = requestedBy,
        requestStatus = requestStatus,
        requestedAt = requestedAt,
        processedAt = processedAt,
        rejectReason = rejectReason,
    )
