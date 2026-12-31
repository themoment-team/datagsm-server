package team.themoment.datagsm.web.domain.client.service.impl

import org.springframework.data.repository.findByIdOrNull
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import team.themoment.datagsm.common.domain.account.entity.constant.AccountRole
import team.themoment.datagsm.common.domain.client.dto.response.ClientUsageResDto
import team.themoment.datagsm.common.domain.client.repository.ClientJpaRepository
import team.themoment.datagsm.common.domain.client.repository.ClientUsageRedisRepository
import team.themoment.datagsm.common.domain.client.repository.UsageScope
import team.themoment.datagsm.web.domain.client.service.QueryClientUsageService
import team.themoment.datagsm.web.global.security.provider.CurrentUserProvider
import team.themoment.datagsm.web.global.usage.UsagePeriod
import team.themoment.sdk.exception.ExpectedException
import java.time.Clock

@Service
class QueryClientUsageServiceImpl(
    private val clientJpaRepository: ClientJpaRepository,
    private val currentUserProvider: CurrentUserProvider,
    private val clientUsageRepository: ClientUsageRedisRepository,
    private val clock: Clock = Clock.systemUTC(),
) : QueryClientUsageService {
    @Transactional(readOnly = true)
    override fun execute(
        clientId: String,
        period: String,
    ): ClientUsageResDto {
        val window = UsagePeriod.parse(period)
        val account = currentUserProvider.getCurrentAccount()
        val client =
            clientJpaRepository.findByIdOrNull(clientId)
                ?: throw ExpectedException("클라이언트를 찾을 수 없습니다.", HttpStatus.NOT_FOUND)
        val isAdmin = account.role == AccountRole.ADMIN || account.role == AccountRole.ROOT
        if (!isAdmin && client.account.id != account.id) {
            throw ExpectedException("클라이언트 사용량을 조회할 권한이 없습니다.", HttpStatus.FORBIDDEN)
        }

        val summary = window.read(clientUsageRepository, client.id, clock, UsageScope.CLIENT)
        return ClientUsageResDto(
            clientId = client.id,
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
