package team.themoment.datagsm.web.domain.project.service.impl

import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import team.themoment.datagsm.common.domain.project.dto.response.ProjectDeletionRequestResDto
import team.themoment.datagsm.common.domain.project.entity.ProjectDeletionRequestJpaEntity
import team.themoment.datagsm.common.domain.project.repository.ProjectDeletionRequestJpaRepository
import team.themoment.datagsm.common.domain.project.repository.ProjectJpaRepository
import team.themoment.datagsm.web.domain.project.mapper.toResDto
import team.themoment.datagsm.web.domain.project.service.ApplyProjectDeletionService
import team.themoment.datagsm.web.global.security.provider.CurrentUserProvider
import team.themoment.sdk.exception.ExpectedException

@Service
class ApplyProjectDeletionServiceImpl(
    private val projectJpaRepository: ProjectJpaRepository,
    private val projectDeletionRequestJpaRepository: ProjectDeletionRequestJpaRepository,
    private val currentUserProvider: CurrentUserProvider,
) : ApplyProjectDeletionService {
    @Transactional
    override fun execute(projectId: Long): ProjectDeletionRequestResDto {
        // Acquire the project lock before a consistent read establishes the MySQL snapshot.
        val project = projectJpaRepository.findByIdForUpdate(projectId)
        val studentId = requireNotNull(currentUserProvider.getCurrentStudent().id)
        if (project == null) {
            throw ExpectedException("프로젝트를 찾을 수 없습니다.", HttpStatus.NOT_FOUND)
        }

        if (project.deletionRequestHolderId != studentId) {
            throw ExpectedException("해당 프로젝트의 삭제를 신청할 권한이 없습니다.", HttpStatus.FORBIDDEN)
        }
        if (projectDeletionRequestJpaRepository.existsByPendingProjectId(projectId)) {
            throw ExpectedException("이미 대기 중인 삭제 신청이 있습니다.", HttpStatus.CONFLICT)
        }

        val request = ProjectDeletionRequestJpaEntity(projectId, project.name, studentId)
        return projectDeletionRequestJpaRepository.save(request).toResDto()
    }
}
