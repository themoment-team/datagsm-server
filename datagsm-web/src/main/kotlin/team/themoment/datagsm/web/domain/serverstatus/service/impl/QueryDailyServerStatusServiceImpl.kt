package team.themoment.datagsm.web.domain.serverstatus.service.impl

import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import team.themoment.datagsm.common.domain.serverstatus.dto.response.DailyStatusResDto
import team.themoment.datagsm.common.domain.serverstatus.dto.response.ServerDailyStatusResDto
import team.themoment.datagsm.common.domain.serverstatus.dto.response.ServerStatusDailyListResDto
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerStatus
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerStatusRetention
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerType
import team.themoment.datagsm.web.domain.serverstatus.dto.internal.HourlyServerStatus
import team.themoment.datagsm.web.domain.serverstatus.service.QueryDailyServerStatusService
import team.themoment.datagsm.web.domain.serverstatus.support.HourlyServerStatusReader
import java.time.Clock
import java.time.LocalDateTime

@Service
class QueryDailyServerStatusServiceImpl(
    private val hourlyServerStatusReader: HourlyServerStatusReader,
    private val clock: Clock = Clock.systemDefaultZone(),
) : QueryDailyServerStatusService {
    @Transactional(readOnly = true)
    override fun execute(): ServerStatusDailyListResDto {
        val now = LocalDateTime.now(clock)
        val endDate = now.toLocalDate()
        val startDate = endDate.minusDays(ServerStatusRetention.HISTORY_DAYS - 1)
        val dates = (0 until ServerStatusRetention.HISTORY_DAYS).map { startDate.plusDays(it) }

        val hourlyByServer =
            hourlyServerStatusReader
                .read(startDate.atStartOfDay(), endDate.plusDays(1).atStartOfDay(), now)
                .groupBy { it.serverType }

        val servers =
            ServerType.entries.map { serverType ->
                val hourly = hourlyByServer[serverType].orEmpty()
                val hourlyByDate = hourly.groupBy { it.hourStart.toLocalDate() }
                ServerDailyStatusResDto(
                    serverType = serverType,
                    serverName = serverType.displayName,
                    uptime = HourlyServerStatus.uptimeOf(hourly),
                    days =
                        dates.map { date ->
                            val dayHourly = hourlyByDate[date].orEmpty()
                            DailyStatusResDto(
                                date = date,
                                status = ServerStatus.mostSevereOf(dayHourly.map { it.status }),
                                uptime = HourlyServerStatus.uptimeOf(dayHourly),
                            )
                        },
                )
            }

        return ServerStatusDailyListResDto(startDate = startDate, endDate = endDate, servers = servers)
    }
}
