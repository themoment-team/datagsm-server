package team.themoment.datagsm.oauth.userinfo.domain.userinfo.service

import org.springframework.stereotype.Component
import team.themoment.datagsm.common.domain.client.repository.ClientUsageRedisRepository
import team.themoment.datagsm.common.domain.client.repository.UsageScope
import team.themoment.datagsm.common.global.usage.UsageRecorder
import java.time.Clock

@Component
class ClientUsageRecorder(
    repository: ClientUsageRedisRepository,
    clock: Clock = Clock.systemUTC(),
) : UsageRecorder(repository, clock, UsageScope.CLIENT) {
    fun record(
        clientId: String,
        status: Int,
        peakBasisPoints: Int?,
    ) = recordUsage(clientId, status, peakBasisPoints)
}
