package team.themoment.datagsm.web.domain.project.service

import team.themoment.datagsm.common.domain.project.dto.response.ProjectDeletionRequestResDto

interface ApplyProjectDeletionService {
    fun execute(projectId: Long): ProjectDeletionRequestResDto
}
