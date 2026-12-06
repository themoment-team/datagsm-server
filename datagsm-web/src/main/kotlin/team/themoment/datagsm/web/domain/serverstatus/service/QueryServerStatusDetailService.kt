package team.themoment.datagsm.web.domain.serverstatus.service

import team.themoment.datagsm.common.domain.serverstatus.dto.response.ServerStatusDetailResDto
import java.time.LocalDate

interface QueryServerStatusDetailService {
    fun execute(date: LocalDate): ServerStatusDetailResDto
}
