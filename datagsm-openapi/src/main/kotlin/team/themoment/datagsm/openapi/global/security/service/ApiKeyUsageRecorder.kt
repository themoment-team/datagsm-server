package team.themoment.datagsm.openapi.global.security.service

import org.springframework.stereotype.Component
import team.themoment.datagsm.common.domain.client.repository.ClientUsageRedisRepository
import team.themoment.datagsm.common.domain.client.repository.UsageScope
import team.themoment.datagsm.common.global.usage.UsageCharge
import team.themoment.datagsm.common.global.usage.UsageRecorder
import java.time.Clock

@Component
class ApiKeyUsageRecorder(
    repository: ClientUsageRedisRepository,
    clock: Clock = Clock.systemUTC(),
) : UsageRecorder(repository, clock, UsageScope.API_KEY) {
    fun record(
        apiKeyId: Long,
        status: Int,
        charge: UsageCharge?,
    ) = recordUsage(apiKeyId.toString(), status, charge = charge)
}
