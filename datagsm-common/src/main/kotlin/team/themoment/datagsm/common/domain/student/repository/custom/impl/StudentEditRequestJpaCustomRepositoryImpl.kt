package team.themoment.datagsm.common.domain.student.repository.custom.impl

import com.querydsl.jpa.impl.JPAQueryFactory
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.support.PageableExecutionUtils
import org.springframework.stereotype.Repository
import team.themoment.datagsm.common.domain.student.dto.request.QueryStudentEditRequestReqDto
import team.themoment.datagsm.common.domain.student.dto.response.StudentEditApplicantSummaryResDto
import team.themoment.datagsm.common.domain.student.dto.response.StudentEditSummaryResDto
import team.themoment.datagsm.common.domain.student.entity.QStudentEditRequestJpaEntity.Companion.studentEditRequestJpaEntity
import team.themoment.datagsm.common.domain.student.entity.QStudentJpaEntity.Companion.studentJpaEntity
import team.themoment.datagsm.common.domain.student.entity.constant.StudentEditField
import team.themoment.datagsm.common.domain.student.entity.constant.StudentEditStatus
import team.themoment.datagsm.common.domain.student.repository.custom.StudentEditRequestJpaCustomRepository

@Repository
class StudentEditRequestJpaCustomRepositoryImpl(
    private val queryFactory: JPAQueryFactory,
) : StudentEditRequestJpaCustomRepository {
    override fun search(
        queryReq: QueryStudentEditRequestReqDto,
        pageable: Pageable,
    ): Page<StudentEditSummaryResDto> {
        val request = studentEditRequestJpaEntity
        val student = studentJpaEntity
        val number = student.studentNumber
        val fullNumber =
            number.studentGrade
                .multiply(1000)
                .add(number.studentClass.multiply(100))
                .add(number.studentNumber)
        val keyword = queryReq.keyword?.trim()?.takeIf { it.isNotEmpty() }
        val conditions =
            listOfNotNull(
                keyword?.let { student.name.contains(it).or(fullNumber.stringValue().contains(it)) },
                queryReq.requestStatus
                    .takeUnless { it == "ALL" }
                    ?.let { request.requestStatus.eq(StudentEditStatus.valueOf(it)) },
                when (queryReq.field) {
                    StudentEditField.DORMITORY_ROOM_NUMBER -> request.requestedRoomNumber.isNotNull
                    StudentEditField.MAJOR_CLUB -> request.changeMajorClub.isTrue
                    StudentEditField.AUTONOMOUS_CLUB -> request.changeAutonomousClub.isTrue
                    null -> null
                },
            ).toTypedArray()
        val content =
            queryFactory
                .select(request, student.name, fullNumber)
                .from(request)
                .join(request.student, student)
                .where(*conditions)
                .orderBy(request.requestedAt.desc(), request.id.desc())
                .offset(pageable.offset)
                .limit(pageable.pageSize.toLong())
                .fetch()
                .map { row ->
                    val item = checkNotNull(row[request])
                    StudentEditSummaryResDto(
                        id = checkNotNull(item.id),
                        requestedBy = StudentEditApplicantSummaryResDto(row[fullNumber], checkNotNull(row[student.name])),
                        fields = item.fields(),
                        requestedAt = item.requestedAt,
                        requestStatus = item.requestStatus,
                    )
                }

        return PageableExecutionUtils.getPage(content, pageable) {
            queryFactory
                .select(request.count())
                .from(request)
                .join(request.student, student)
                .where(*conditions)
                .fetchOne() ?: 0L
        }
    }
}
