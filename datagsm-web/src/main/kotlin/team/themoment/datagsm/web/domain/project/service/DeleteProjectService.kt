package team.themoment.datagsm.web.domain.project.service

interface DeleteProjectService {
    fun execute(
        projectId: Long,
        approvedRequestId: Long? = null,
    )
}
