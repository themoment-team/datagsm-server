package team.themoment.datagsm.web.domain.student.service

import team.themoment.datagsm.common.domain.student.dto.request.QueryStudentEditRequestReqDto
import team.themoment.datagsm.common.domain.student.dto.request.RejectStudentEditReqDto
import team.themoment.datagsm.common.domain.student.dto.response.ApplyStudentEditResDto
import team.themoment.datagsm.common.domain.student.dto.response.StudentEditRequestListResDto
import team.themoment.datagsm.common.domain.student.dto.response.StudentEditRequestResDto
import team.themoment.datagsm.common.domain.student.dto.response.StudentResDto
import tools.jackson.databind.JsonNode

interface StudentEditRequestService {
    fun apply(body: JsonNode): ApplyStudentEditResDto

    fun search(queryReq: QueryStudentEditRequestReqDto): StudentEditRequestListResDto

    fun get(requestId: Long): StudentEditRequestResDto

    fun accept(requestId: Long): StudentResDto

    fun reject(
        requestId: Long,
        reqDto: RejectStudentEditReqDto,
    )
}
