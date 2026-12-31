package team.themoment.datagsm.common.domain.project.repository.custom.impl

import jakarta.persistence.EntityManager
import jakarta.persistence.Query
import jakarta.persistence.Tuple
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.support.PageableExecutionUtils
import org.springframework.stereotype.Repository
import team.themoment.datagsm.common.domain.project.dto.internal.ProjectReviewRequestSummaryDto
import team.themoment.datagsm.common.domain.project.entity.constant.ProjectRequestStatus
import team.themoment.datagsm.common.domain.project.entity.constant.ProjectReviewRequestType
import team.themoment.datagsm.common.domain.project.repository.custom.ProjectReviewRequestQueryRepository
import team.themoment.datagsm.common.domain.student.dto.internal.ParticipantInfoDto
import team.themoment.datagsm.common.domain.student.entity.StudentNumber
import team.themoment.datagsm.common.domain.student.entity.constant.Major
import team.themoment.datagsm.common.domain.student.entity.constant.Sex
import java.time.LocalDateTime

/** 신규·수정 신청과 삭제 신청은 테이블이 다르고 QueryDSL JPA는 UNION을 지원하지 않아 JPQL로 합친다 */
@Repository
class ProjectReviewRequestQueryRepositoryImpl(
    private val entityManager: EntityManager,
) : ProjectReviewRequestQueryRepository {
    override fun searchReviewRequestWithPaging(
        requestStatus: ProjectRequestStatus?,
        type: ProjectReviewRequestType?,
        projectName: String?,
        pageable: Pageable,
    ): Page<ProjectReviewRequestSummaryDto> {
        val parameters =
            listOfNotNull(
                requestStatus?.let { "requestStatus" to it },
                projectName?.let { "projectName" to it },
            ).toMap()
        val sources = sourcesOf(type, parameters.keys)

        val content =
            entityManager
                .createQuery(
                    listQuery(sources),
                    Tuple::class.java,
                ).bind(parameters)
                .setFirstResult(pageable.offset.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
                .setMaxResults(pageable.pageSize)
                .resultList
                .map { (it as Tuple).toSummary() }

        return PageableExecutionUtils.getPage(content, pageable) {
            sources.sumOf {
                entityManager
                    .createQuery("select count(request)" + it.fromClause, Long::class.javaObjectType)
                    .bind(parameters)
                    .singleResult as Long
            }
        }
    }

    /** UNION 뒤에 ORDER BY를 바로 붙이면 마지막 SELECT에만 적용되므로 서브쿼리로 감싸 합친 결과를 정렬한다 */
    private fun listQuery(sources: List<Source>): String =
        COLUMNS.joinToString(prefix = "select ") { "merged.$it as $it" } +
            sources.joinToString(" union all ", prefix = " from (", postfix = ") merged") { it.selectClause + it.fromClause } +
            " order by merged.requestedAt desc, merged.type asc, merged.id desc"

    private fun sourcesOf(
        type: ProjectReviewRequestType?,
        filters: Set<String>,
    ): List<Source> {
        val editTypeCondition =
            when (type) {
                ProjectReviewRequestType.CREATION -> "request.originalProject is null"
                ProjectReviewRequestType.MODIFICATION -> "request.originalProject is not null"
                else -> null
            }
        val editRequests =
            Source(
                selectClause =
                    selectClause(
                        type = "case when request.originalProject is null then 'CREATION' else 'MODIFICATION' end",
                        projectName = "request.name",
                        iconKey = "request.iconKey",
                    ),
                fromClause =
                    " from ProjectEditRequestJpaEntity request left join request.requestedBy student" +
                        whereClause("request.name", filters, editTypeCondition),
            )
        val deletionRequests =
            Source(
                selectClause =
                    selectClause(
                        type = "'DELETION'",
                        projectName = "request.projectName",
                        iconKey = "project.iconKey",
                    ),
                fromClause =
                    " from ProjectDeletionRequestJpaEntity request" +
                        " left join StudentJpaEntity student on student.id = request.requestedById" +
                        " left join ProjectJpaEntity project on project.id = request.projectId" +
                        whereClause("request.projectName", filters),
            )

        return when (type) {
            null -> listOf(editRequests, deletionRequests)
            ProjectReviewRequestType.DELETION -> listOf(deletionRequests)
            else -> listOf(editRequests)
        }
    }

    private fun selectClause(
        type: String,
        projectName: String,
        iconKey: String,
    ): String =
        "select request.id as id, $type as type, $projectName as projectName, $iconKey as iconKey," +
            " request.requestedAt as requestedAt, request.requestStatus as requestStatus," +
            " student.id as studentId, student.name as studentName, student.email as studentEmail," +
            " student.studentNumber.studentGrade as studentGrade," +
            " student.studentNumber.studentClass as studentClass," +
            " student.studentNumber.studentNumber as studentNumber," +
            " student.major as major, student.sex as sex"

    private fun whereClause(
        nameColumn: String,
        filters: Set<String>,
        typeCondition: String? = null,
    ): String {
        val conditions =
            listOfNotNull(
                typeCondition,
                "request.requestStatus = :requestStatus".takeIf { "requestStatus" in filters },
                // LIKE와 달리 검색어의 %와 _를 이스케이프하지 않아도 된다
                "locate(:projectName, $nameColumn) > 0".takeIf { "projectName" in filters },
            )
        return if (conditions.isEmpty()) "" else conditions.joinToString(" and ", prefix = " where ")
    }

    private fun Query.bind(parameters: Map<String, Any>): Query =
        apply { parameters.forEach { (name, value) -> setParameter(name, value) } }

    private fun Tuple.toSummary(): ProjectReviewRequestSummaryDto =
        ProjectReviewRequestSummaryDto(
            id = value("id"),
            type = ProjectReviewRequestType.valueOf(value("type")),
            projectName = value("projectName"),
            iconKey = value("iconKey"),
            requestedBy = value<Long?>("studentId")?.let { toParticipantInfo(it) },
            requestedAt = value<LocalDateTime>("requestedAt"),
            requestStatus = value("requestStatus"),
        )

    private fun Tuple.toParticipantInfo(studentId: Long): ParticipantInfoDto =
        ParticipantInfoDto(
            id = studentId,
            name = value("studentName"),
            email = value("studentEmail"),
            studentNumber = StudentNumber(value("studentGrade"), value("studentClass"), value("studentNumber")).fullStudentNumber,
            major = value<Major?>("major"),
            sex = value<Sex>("sex"),
        )

    private inline fun <reified T> Tuple.value(alias: String): T = get(alias) as T

    private data class Source(
        val selectClause: String,
        val fromClause: String,
    )

    companion object {
        private val COLUMNS =
            listOf(
                "id",
                "type",
                "projectName",
                "iconKey",
                "requestedAt",
                "requestStatus",
                "studentId",
                "studentName",
                "studentEmail",
                "studentGrade",
                "studentClass",
                "studentNumber",
                "major",
                "sex",
            )
    }
}
