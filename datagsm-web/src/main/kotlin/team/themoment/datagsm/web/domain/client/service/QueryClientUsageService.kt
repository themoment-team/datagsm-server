package team.themoment.datagsm.web.domain.client.service

import team.themoment.datagsm.common.domain.client.dto.response.ClientUsageResDto

interface QueryClientUsageService {
    fun execute(
        clientId: String,
        period: String,
    ): ClientUsageResDto
}
