package team.themoment.datagsm.web.domain.student.service

import team.themoment.datagsm.common.domain.student.dto.response.StudentResDto

interface AcceptStudentEditRequestService {
    fun execute(requestId: Long): StudentResDto
}
