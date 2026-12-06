package team.themoment.datagsm.web.domain.serverstatus.service.impl

import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import team.themoment.datagsm.common.domain.serverstatus.dto.request.QueryServerIncidentReqDto
import team.themoment.datagsm.common.domain.serverstatus.dto.response.ServerIncidentListResDto
import team.themoment.datagsm.common.domain.serverstatus.dto.response.ServerIncidentResDto
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerStatus
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerStatusRetention
import team.themoment.datagsm.common.domain.serverstatus.repository.ServerStatusChangeJpaRepository
import team.themoment.datagsm.web.domain.serverstatus.service.QueryServerIncidentService
import java.time.Clock
import java.time.Duration
import java.time.LocalDateTime

@Service
class QueryServerIncidentServiceImpl(
    private val serverStatusChangeJpaRepository: ServerStatusChangeJpaRepository,
    private val clock: Clock = Clock.systemDefaultZone(),
) : QueryServerIncidentService {
    // 장애로 바뀐 기록부터 같은 서버의 다음 상태 변경까지를 한 번의 장애로 본다.
    @Transactional(readOnly = true)
    override fun execute(queryReq: QueryServerIncidentReqDto): ServerIncidentListResDto {
        val now = LocalDateTime.now(clock)
        val changesByServer =
            serverStatusChangeJpaRepository
                .findAllChangedSince(now.minusDays(ServerStatusRetention.HISTORY_DAYS))
                .groupBy { it.serverType }

        val incidents =
            changesByServer
                .flatMap { (serverType, changes) ->
                    changes.mapIndexedNotNull { index, change ->
                        if (change.currentStatus != ServerStatus.OUTAGE) return@mapIndexedNotNull null
                        val endedAt = changes.getOrNull(index + 1)?.changedAt
                        ServerIncidentResDto(
                            serverType = serverType,
                            serverName = serverType.displayName,
                            startedAt = change.changedAt,
                            endedAt = endedAt,
                            durationSeconds = Duration.between(change.changedAt, endedAt ?: now).seconds,
                            ongoing = endedAt == null,
                        )
                    }
                }.sortedByDescending { it.startedAt }
                .take(queryReq.limit)

        return ServerIncidentListResDto(incidents = incidents)
    }
}
