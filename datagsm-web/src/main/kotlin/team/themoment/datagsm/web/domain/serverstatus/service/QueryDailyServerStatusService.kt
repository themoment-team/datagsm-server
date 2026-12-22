package team.themoment.datagsm.web.domain.serverstatus.service

import team.themoment.datagsm.common.domain.serverstatus.dto.response.ServerStatusDailyListResDto

interface QueryDailyServerStatusService {
    fun execute(): ServerStatusDailyListResDto
}
