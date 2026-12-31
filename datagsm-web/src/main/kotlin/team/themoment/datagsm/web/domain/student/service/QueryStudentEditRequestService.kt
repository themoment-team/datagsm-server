package team.themoment.datagsm.web.domain.student.service

import team.themoment.datagsm.common.domain.student.dto.request.QueryStudentEditRequestReqDto
import team.themoment.datagsm.common.domain.student.dto.response.StudentEditRequestListResDto
import team.themoment.datagsm.common.domain.student.dto.response.StudentEditRequestResDto

interface QueryStudentEditRequestService {
    fun execute(queryReq: QueryStudentEditRequestReqDto): StudentEditRequestListResDto

    fun executeById(requestId: Long): StudentEditRequestResDto
}
