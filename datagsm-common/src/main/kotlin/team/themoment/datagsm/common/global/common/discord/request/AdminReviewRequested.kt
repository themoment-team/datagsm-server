package team.themoment.datagsm.common.global.common.discord.request

sealed interface AdminReviewRequested {
    val requesterName: String

    data class TeacherSignup(
        override val requesterName: String,
        val department: String,
    ) : AdminReviewRequested

    data class Project(
        val type: Type,
        override val requesterName: String,
        val projectName: String,
        val deploymentUrl: String?,
        val repositories: List<String>,
    ) : AdminReviewRequested {
        enum class Type(
            val title: String,
        ) {
            CREATION("프로젝트 등록 신청 접수"),
            MODIFICATION("프로젝트 수정 신청 접수"),
            DELETION("프로젝트 삭제 신청 접수"),
        }
    }
}
