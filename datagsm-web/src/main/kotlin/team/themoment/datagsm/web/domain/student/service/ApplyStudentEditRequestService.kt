package team.themoment.datagsm.web.domain.student.service

import team.themoment.datagsm.common.domain.student.dto.response.ApplyStudentEditResDto
import tools.jackson.databind.JsonNode

interface ApplyStudentEditRequestService {
    fun execute(body: JsonNode): ApplyStudentEditResDto
}
