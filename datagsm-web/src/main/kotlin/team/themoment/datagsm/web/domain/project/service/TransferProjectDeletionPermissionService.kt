package team.themoment.datagsm.web.domain.project.service

import team.themoment.datagsm.common.domain.project.dto.request.TransferProjectDeletionPermissionReqDto

interface TransferProjectDeletionPermissionService {
    fun execute(
        projectId: Long,
        reqDto: TransferProjectDeletionPermissionReqDto,
    )
}
