package team.themoment.datagsm.common.domain.student.repository.custom

import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import team.themoment.datagsm.common.domain.student.dto.request.QueryStudentEditRequestReqDto
import team.themoment.datagsm.common.domain.student.dto.response.StudentEditSummaryResDto

interface StudentEditRequestJpaCustomRepository {
    fun search(
        queryReq: QueryStudentEditRequestReqDto,
        pageable: Pageable,
    ): Page<StudentEditSummaryResDto>
}
