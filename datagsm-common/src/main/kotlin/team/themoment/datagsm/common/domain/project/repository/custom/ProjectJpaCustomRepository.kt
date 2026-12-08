package team.themoment.datagsm.common.domain.project.repository.custom

import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import team.themoment.datagsm.common.domain.project.entity.ProjectJpaEntity
import team.themoment.datagsm.common.domain.project.entity.constant.ProjectCategory
import team.themoment.datagsm.common.domain.project.entity.constant.ProjectSortBy
import team.themoment.datagsm.common.domain.project.entity.constant.ProjectStatus
import team.themoment.datagsm.common.global.constant.SortDirection

interface ProjectJpaCustomRepository {
    fun refreshForUpdate(project: ProjectJpaEntity)

    fun searchProjectWithPaging(
        id: Long?,
        name: String?,
        clubId: Long?,
        status: ProjectStatus?,
        category: ProjectCategory?,
        pageable: Pageable,
        sortBy: ProjectSortBy?,
        sortDirection: SortDirection,
    ): Page<ProjectJpaEntity>

    fun findAllByParticipantId(studentId: Long): List<ProjectJpaEntity>

    fun findAllByParticipantOrApplicant(studentId: Long): List<ProjectJpaEntity>
}
