package team.themoment.datagsm.common.domain.project.repository.custom.impl

import com.querydsl.core.types.OrderSpecifier
import com.querydsl.jpa.impl.JPAQueryFactory
import jakarta.persistence.EntityManager
import jakarta.persistence.LockModeType
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.support.PageableExecutionUtils
import org.springframework.stereotype.Repository
import team.themoment.datagsm.common.domain.project.entity.ProjectJpaEntity
import team.themoment.datagsm.common.domain.project.entity.QProjectJpaEntity.Companion.projectJpaEntity
import team.themoment.datagsm.common.domain.project.entity.constant.ProjectCategory
import team.themoment.datagsm.common.domain.project.entity.constant.ProjectSortBy
import team.themoment.datagsm.common.domain.project.entity.constant.ProjectStatus
import team.themoment.datagsm.common.domain.project.repository.custom.ProjectJpaCustomRepository
import team.themoment.datagsm.common.domain.student.entity.QStudentJpaEntity
import team.themoment.datagsm.common.domain.student.entity.QStudentJpaEntity.Companion.studentJpaEntity
import team.themoment.datagsm.common.global.constant.SortDirection

@Repository
class ProjectJpaCustomRepositoryImpl(
    private val jpaQueryFactory: JPAQueryFactory,
    private val entityManager: EntityManager,
) : ProjectJpaCustomRepository {
    private val participant = QStudentJpaEntity("myProjectParticipant")

    override fun refreshForUpdate(project: ProjectJpaEntity) {
        entityManager.refresh(project, LockModeType.PESSIMISTIC_WRITE)
    }

    override fun findAllByParticipantOrApplicant(studentId: Long): List<ProjectJpaEntity> {
        val projectIds =
            jpaQueryFactory
                .select(projectJpaEntity.id)
                .from(projectJpaEntity)
                .leftJoin(projectJpaEntity.participants, participant)
                .where(
                    projectJpaEntity.appliedBy.id
                        .eq(studentId)
                        .or(participant.id.eq(studentId)),
                ).distinct()
                .fetch()

        if (projectIds.isEmpty()) return emptyList()

        val content =
            jpaQueryFactory
                .selectFrom(projectJpaEntity)
                .leftJoin(projectJpaEntity.club)
                .fetchJoin()
                .leftJoin(projectJpaEntity.appliedBy)
                .fetchJoin()
                .where(projectJpaEntity.id.`in`(projectIds))
                .fetch()

        jpaQueryFactory
            .selectFrom(projectJpaEntity)
            .leftJoin(projectJpaEntity.participants)
            .fetchJoin()
            .where(projectJpaEntity.id.`in`(projectIds))
            .fetch()

        jpaQueryFactory
            .selectFrom(projectJpaEntity)
            .leftJoin(projectJpaEntity.repositories)
            .fetchJoin()
            .where(projectJpaEntity.id.`in`(projectIds))
            .fetch()

        jpaQueryFactory
            .selectFrom(projectJpaEntity)
            .leftJoin(projectJpaEntity.techStacks)
            .fetchJoin()
            .where(projectJpaEntity.id.`in`(projectIds))
            .fetch()

        jpaQueryFactory
            .selectFrom(projectJpaEntity)
            .leftJoin(projectJpaEntity.categories)
            .fetchJoin()
            .where(projectJpaEntity.id.`in`(projectIds))
            .fetch()

        return content
    }

    override fun searchProjectWithPaging(
        id: Long?,
        name: String?,
        clubId: Long?,
        status: ProjectStatus?,
        category: ProjectCategory?,
        pageable: Pageable,
        sortBy: ProjectSortBy?,
        sortDirection: SortDirection,
    ): Page<ProjectJpaEntity> {
        var searchResult =
            searchProjectWithCondition(id, name, clubId, status, category, pageable, sortBy, sortDirection, useStartsWith = true)
        if (searchResult.content.isEmpty() && name != null) {
            searchResult =
                searchProjectWithCondition(id, name, clubId, status, category, pageable, sortBy, sortDirection, useStartsWith = false)
        }
        return searchResult
    }

    private fun searchProjectWithCondition(
        projectId: Long?,
        projectName: String?,
        clubId: Long?,
        status: ProjectStatus?,
        category: ProjectCategory?,
        pageable: Pageable,
        sortBy: ProjectSortBy?,
        sortDirection: SortDirection,
        useStartsWith: Boolean,
    ): Page<ProjectJpaEntity> {
        val orderSpecifier = createOrderSpecifier(sortBy, sortDirection)

        // 1쿼리: 페이지네이션 적용하여 project ID만 조회
        val projectIds =
            jpaQueryFactory
                .select(projectJpaEntity.id)
                .from(projectJpaEntity)
                .where(
                    projectId?.let { projectJpaEntity.id.eq(it) },
                    projectName?.let {
                        if (useStartsWith) projectJpaEntity.name.startsWith(it) else projectJpaEntity.name.contains(it)
                    },
                    clubId?.let { projectJpaEntity.club.id.eq(it) },
                    status?.let { projectJpaEntity.status.eq(it) },
                    category?.let { projectJpaEntity.categories.contains(it) },
                ).apply {
                    orderSpecifier?.let { orderBy(it) }
                }.offset(pageable.offset)
                .limit(pageable.pageSize.toLong())
                .fetch()

        // 2쿼리: ID IN절로 club + participants + repositories + techStacks 한 번에 fetchJoin
        // categories는 카테시안 곱을 키우지 않도록 별도 쿼리로 영속성 컨텍스트에 채운다
        val content =
            if (projectIds.isEmpty()) {
                emptyList()
            } else {
                jpaQueryFactory
                    .selectFrom(projectJpaEntity)
                    .leftJoin(projectJpaEntity.club)
                    .fetchJoin()
                    .leftJoin(projectJpaEntity.participants)
                    .fetchJoin()
                    .leftJoin(projectJpaEntity.repositories)
                    .fetchJoin()
                    .leftJoin(projectJpaEntity.techStacks)
                    .fetchJoin()
                    .where(projectJpaEntity.id.`in`(projectIds))
                    .apply { orderSpecifier?.let { orderBy(it) } }
                    .fetch()
                    .distinct()
                    .also { fetchCategories(projectIds) }
            }

        val countQuery =
            jpaQueryFactory
                .select(projectJpaEntity.count())
                .from(projectJpaEntity)
                .where(
                    projectId?.let { projectJpaEntity.id.eq(it) },
                    projectName?.let {
                        if (useStartsWith) projectJpaEntity.name.startsWith(it) else projectJpaEntity.name.contains(it)
                    },
                    clubId?.let { projectJpaEntity.club.id.eq(it) },
                    status?.let { projectJpaEntity.status.eq(it) },
                    category?.let { projectJpaEntity.categories.contains(it) },
                )

        return PageableExecutionUtils.getPage(content, pageable) { countQuery.fetchOne() ?: 0L }
    }

    private fun fetchCategories(projectIds: List<Long>) {
        jpaQueryFactory
            .selectFrom(projectJpaEntity)
            .leftJoin(projectJpaEntity.categories)
            .fetchJoin()
            .where(projectJpaEntity.id.`in`(projectIds))
            .fetch()
    }

    override fun findAllByParticipantId(studentId: Long): List<ProjectJpaEntity> =
        jpaQueryFactory
            .selectFrom(projectJpaEntity)
            .leftJoin(projectJpaEntity.club)
            .fetchJoin()
            .join(projectJpaEntity.participants, studentJpaEntity)
            .where(studentJpaEntity.id.eq(studentId))
            .fetch()

    private fun createOrderSpecifier(
        sortBy: ProjectSortBy?,
        sortDirection: SortDirection,
    ): OrderSpecifier<*>? {
        if (sortBy == null) return null

        val path =
            when (sortBy) {
                ProjectSortBy.ID -> projectJpaEntity.id
                ProjectSortBy.NAME -> projectJpaEntity.name
            }

        return when (sortDirection) {
            SortDirection.ASC -> path.asc()
            SortDirection.DESC -> path.desc()
        }
    }
}
