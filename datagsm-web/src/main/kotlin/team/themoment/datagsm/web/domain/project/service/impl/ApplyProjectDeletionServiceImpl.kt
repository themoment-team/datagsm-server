package team.themoment.datagsm.web.domain.project.service.impl

import org.springframework.context.ApplicationEventPublisher
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import team.themoment.datagsm.common.domain.project.dto.response.ProjectDeletionRequestResDto
import team.themoment.datagsm.common.domain.project.entity.ProjectDeletionRequestJpaEntity
import team.themoment.datagsm.common.domain.project.repository.ProjectDeletionRequestJpaRepository
import team.themoment.datagsm.common.domain.project.repository.ProjectJpaRepository
import team.themoment.datagsm.common.global.common.discord.request.AdminReviewRequested
import team.themoment.datagsm.web.domain.project.mapper.ProjectEditRequestMapper
import team.themoment.datagsm.web.domain.project.mapper.toResDto
import team.themoment.datagsm.web.domain.project.service.ApplyProjectDeletionService
import team.themoment.datagsm.web.global.security.provider.CurrentUserProvider
import team.themoment.sdk.exception.ExpectedException

@Service
class ApplyProjectDeletionServiceImpl(
    private val projectJpaRepository: ProjectJpaRepository,
    private val projectDeletionRequestJpaRepository: ProjectDeletionRequestJpaRepository,
    private val projectEditRequestMapper: ProjectEditRequestMapper,
    private val currentUserProvider: CurrentUserProvider,
    private val eventPublisher: ApplicationEventPublisher,
) : ApplyProjectDeletionService {
    @Transactional
    override fun execute(projectId: Long): ProjectDeletionRequestResDto {
        // Acquire the project lock before a consistent read establishes the MySQL snapshot.
        val project = projectJpaRepository.findByIdForUpdate(projectId)
        val student = currentUserProvider.getCurrentStudent()
        val studentId = requireNotNull(student.id)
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
        val response =
            projectDeletionRequestJpaRepository
                .save(request)
                .toResDto(projectEditRequestMapper.toParticipantInfo(student))
        eventPublisher.publishEvent(
            AdminReviewRequested.Project(
                type = AdminReviewRequested.Project.Type.DELETION,
                requesterName = student.name,
                projectName = project.name,
                deploymentUrl = project.deploymentUrl,
                repositories = project.repositories.toList(),
            ),
        )
        return response
    }
}
