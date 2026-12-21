package team.themoment.datagsm.web.domain.client.service.impl

import org.springframework.dao.DataAccessException
import org.springframework.data.repository.findByIdOrNull
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import team.themoment.datagsm.common.domain.account.entity.constant.AccountRole
import team.themoment.datagsm.common.domain.client.dto.response.ClientUsagePointResDto
import team.themoment.datagsm.common.domain.client.dto.response.ClientUsageResDto
import team.themoment.datagsm.common.domain.client.repository.ClientJpaRepository
import team.themoment.datagsm.common.domain.client.repository.ClientUsageRedisRepository
import team.themoment.datagsm.web.domain.client.service.QueryClientUsageService
import team.themoment.datagsm.web.global.security.provider.CurrentUserProvider
import team.themoment.sdk.exception.ExpectedException
import team.themoment.sdk.logging.logger.logger
import java.time.Clock
import java.time.Duration
import java.time.temporal.ChronoUnit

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
        val window =
            UsagePeriod.entries.firstOrNull { it.parameter == period }
                ?: throw ExpectedException("지원하지 않는 조회 기간입니다.", HttpStatus.BAD_REQUEST)
        val account = currentUserProvider.getCurrentAccount()
        val client =
            clientJpaRepository.findByIdOrNull(clientId)
                ?: throw ExpectedException("클라이언트를 찾을 수 없습니다.", HttpStatus.NOT_FOUND)
        val isAdmin = account.role == AccountRole.ADMIN || account.role == AccountRole.ROOT
        if (!isAdmin && client.account.id != account.id) {
            throw ExpectedException("클라이언트 사용량을 조회할 권한이 없습니다.", HttpStatus.FORBIDDEN)
        }

        val to = clock.instant().truncatedTo(ChronoUnit.MINUTES)
        val from = to.minus(window.interval.multipliedBy(window.count.toLong()))
        val buckets =
            try {
                clientUsageRepository.read(client.id, from, window.interval, window.count)
            } catch (exception: DataAccessException) {
                logger().warn("Failed to query UserInfo usage", exception)
                throw ExpectedException("사용량을 조회할 수 없습니다.", HttpStatus.SERVICE_UNAVAILABLE)
            }
        val totalRequests = buckets.sumOf { it.totalRequests }
        val errorRequests = buckets.sumOf { it.errorRequests }
        return ClientUsageResDto(
            clientId = client.id,
            period = period,
            bucketSize = window.bucketSize,
            from = from,
            to = to,
            totalRequests = totalRequests,
            errorRequests = errorRequests,
            peakUsagePercent = buckets.mapNotNull { it.peakBasisPoints }.maxOrNull()?.div(100.0),
            errorRatePercent = if (totalRequests == 0L) 0.0 else errorRequests.toDouble() / totalRequests * 100,
            hasFullCoverage = buckets.all { it.hasFullCoverage },
            series =
                buckets.mapIndexed { index, bucket ->
                    val start = from.plus(window.interval.multipliedBy(index.toLong()))
                    ClientUsagePointResDto(start, start.plus(window.interval), bucket.totalRequests, bucket.hasFullCoverage)
                },
        )
    }

    private enum class UsagePeriod(
        val parameter: String,
        val bucketSize: String,
        val interval: Duration,
        val count: Int,
    ) {
        HOURS_24("24h", "1h", Duration.ofHours(1), 24),
        DAYS_7("7d", "1d", Duration.ofDays(1), 7),
        DAYS_30("30d", "1d", Duration.ofDays(1), 30),
    }
}
