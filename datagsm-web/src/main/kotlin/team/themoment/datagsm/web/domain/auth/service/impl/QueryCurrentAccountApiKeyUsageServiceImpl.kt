package team.themoment.datagsm.web.domain.auth.service.impl

import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import team.themoment.datagsm.common.domain.auth.dto.response.ApiKeyUsageResDto
import team.themoment.datagsm.common.domain.auth.repository.ApiKeyJpaRepository
import team.themoment.datagsm.common.domain.client.repository.ClientUsageRedisRepository
import team.themoment.datagsm.common.domain.client.repository.UsageScope
import team.themoment.datagsm.web.domain.auth.service.QueryCurrentAccountApiKeyUsageService
import team.themoment.datagsm.web.global.security.provider.CurrentUserProvider
import team.themoment.datagsm.web.global.usage.UsagePeriod
import team.themoment.sdk.exception.ExpectedException
import java.time.Clock

@Service
class QueryCurrentAccountApiKeyUsageServiceImpl(
    private val apiKeyJpaRepository: ApiKeyJpaRepository,
    private val currentUserProvider: CurrentUserProvider,
    private val usageRepository: ClientUsageRedisRepository,
    private val clock: Clock = Clock.systemUTC(),
) : QueryCurrentAccountApiKeyUsageService {
    @Transactional(readOnly = true)
    override fun execute(period: String): ApiKeyUsageResDto {
        val window = UsagePeriod.parse(period)
        val account = currentUserProvider.getCurrentAccount()
        val apiKey =
            apiKeyJpaRepository.findByAccount(account).orElseThrow {
                ExpectedException("API 키를 찾을 수 없습니다.", HttpStatus.NOT_FOUND)
            }
        val apiKeyId = requireNotNull(apiKey.id)
        val summary = window.read(usageRepository, apiKeyId.toString(), clock, UsageScope.API_KEY)
        return ApiKeyUsageResDto(
            apiKeyId = apiKeyId,
            period = summary.period,
            bucketSize = summary.bucketSize,
            from = summary.from,
            to = summary.to,
            totalRequests = summary.totalRequests,
            errorRequests = summary.errorRequests,
            peakUsagePercent = summary.peakUsagePercent,
            errorRatePercent = summary.errorRatePercent,
            hasFullCoverage = summary.hasFullCoverage,
            series = summary.series,
        )
    }
}
