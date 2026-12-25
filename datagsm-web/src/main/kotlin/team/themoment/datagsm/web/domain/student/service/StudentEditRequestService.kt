package team.themoment.datagsm.web.domain.student.service

import team.themoment.datagsm.common.domain.student.dto.request.ApplyStudentEditReqDto
import team.themoment.datagsm.common.domain.student.dto.request.QueryStudentEditRequestReqDto
import team.themoment.datagsm.common.domain.student.dto.request.RejectStudentEditReqDto
import team.themoment.datagsm.common.domain.student.dto.response.ApplyStudentEditResDto
import team.themoment.datagsm.common.domain.student.dto.response.StudentEditRequestListResDto
import team.themoment.datagsm.common.domain.student.dto.response.StudentEditRequestResDto
import team.themoment.datagsm.common.domain.student.dto.response.StudentResDto

interface StudentEditRequestService {
    fun apply(reqDto: ApplyStudentEditReqDto): ApplyStudentEditResDto

    fun search(queryReq: QueryStudentEditRequestReqDto): StudentEditRequestListResDto

    fun get(requestId: Long): StudentEditRequestResDto

    fun accept(requestId: Long): StudentResDto

    fun reject(
        requestId: Long,
        reqDto: RejectStudentEditReqDto,
    )
}
