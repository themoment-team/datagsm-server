package team.themoment.datagsm.web.domain.student.service

import team.themoment.datagsm.common.domain.student.dto.request.RejectStudentEditReqDto

interface RejectStudentEditRequestService {
    fun execute(
        requestId: Long,
        reqDto: RejectStudentEditReqDto,
    )
}
