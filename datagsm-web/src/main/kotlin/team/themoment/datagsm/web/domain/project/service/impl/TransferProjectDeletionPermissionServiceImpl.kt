package team.themoment.datagsm.web.domain.project.service.impl

import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import team.themoment.datagsm.common.domain.project.dto.request.TransferProjectDeletionPermissionReqDto
import team.themoment.datagsm.common.domain.project.repository.ProjectDeletionRequestJpaRepository
import team.themoment.datagsm.common.domain.project.repository.ProjectJpaRepository
import team.themoment.datagsm.web.domain.project.service.TransferProjectDeletionPermissionService
import team.themoment.datagsm.web.global.security.provider.CurrentUserProvider
import team.themoment.sdk.exception.ExpectedException

@Service
class TransferProjectDeletionPermissionServiceImpl(
    private val projectJpaRepository: ProjectJpaRepository,
    private val projectDeletionRequestJpaRepository: ProjectDeletionRequestJpaRepository,
    private val currentUserProvider: CurrentUserProvider,
) : TransferProjectDeletionPermissionService {
    @Transactional
    override fun execute(
        projectId: Long,
        reqDto: TransferProjectDeletionPermissionReqDto,
    ) {
        // Acquire the project lock before a consistent read establishes the MySQL snapshot.
        val project = projectJpaRepository.findByIdForUpdate(projectId)
        val studentId = requireNotNull(currentUserProvider.getCurrentStudent().id)
        if (project == null) {
            throw ExpectedException("프로젝트를 찾을 수 없습니다.", HttpStatus.NOT_FOUND)
        }

        if (project.deletionRequestHolderId != studentId) {
            throw ExpectedException("삭제 신청 권한을 양도할 수 없습니다.", HttpStatus.FORBIDDEN)
        }
        val applicantId = project.appliedBy?.id
        val targetId = reqDto.studentId
        if (targetId == studentId || (targetId != applicantId && project.participants.none { it.id == targetId })) {
            throw ExpectedException("다른 프로젝트 참여자 또는 최초 등록자에게만 삭제 신청 권한을 양도할 수 있습니다.", HttpStatus.BAD_REQUEST)
        }
        if (projectDeletionRequestJpaRepository.existsByPendingProjectId(projectId)) {
            throw ExpectedException("대기 중인 삭제 신청이 있어 권한을 양도할 수 없습니다.", HttpStatus.CONFLICT)
        }

        project.delegatedDeletionRequesterId = targetId.takeUnless { it == applicantId }
    }
}
