package team.themoment.datagsm.web.domain.auth.service

import team.themoment.datagsm.common.domain.auth.dto.response.ApiKeyUsageResDto

interface QueryCurrentAccountApiKeyUsageService {
    fun execute(period: String): ApiKeyUsageResDto
}
