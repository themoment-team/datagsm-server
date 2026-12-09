package team.themoment.datagsm.web.domain.serverstatus.service

import team.themoment.datagsm.common.domain.serverstatus.dto.request.QueryServerIncidentReqDto
import team.themoment.datagsm.common.domain.serverstatus.dto.response.ServerIncidentListResDto

interface QueryServerIncidentService {
    fun execute(queryReq: QueryServerIncidentReqDto): ServerIncidentListResDto
}
