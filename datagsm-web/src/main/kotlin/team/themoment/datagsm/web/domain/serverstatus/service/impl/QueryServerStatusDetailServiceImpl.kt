package team.themoment.datagsm.web.domain.serverstatus.service.impl

import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import team.themoment.datagsm.common.domain.serverstatus.dto.response.HourlyStatusResDto
import team.themoment.datagsm.common.domain.serverstatus.dto.response.ServerHourlyStatusResDto
import team.themoment.datagsm.common.domain.serverstatus.dto.response.ServerStatusChangeResDto
import team.themoment.datagsm.common.domain.serverstatus.dto.response.ServerStatusDetailResDto
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerStatus
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerStatusRetention
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerType
import team.themoment.datagsm.common.domain.serverstatus.repository.ServerStatusChangeJpaRepository
import team.themoment.datagsm.web.domain.serverstatus.dto.internal.HourlyServerStatus
import team.themoment.datagsm.web.domain.serverstatus.service.QueryServerStatusDetailService
import team.themoment.datagsm.web.domain.serverstatus.support.HourlyServerStatusReader
import team.themoment.sdk.exception.ExpectedException
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime

@Service
class QueryServerStatusDetailServiceImpl(
    private val hourlyServerStatusReader: HourlyServerStatusReader,
    private val serverStatusChangeJpaRepository: ServerStatusChangeJpaRepository,
    private val clock: Clock = Clock.systemDefaultZone(),
) : QueryServerStatusDetailService {
    @Transactional(readOnly = true)
    override fun execute(date: LocalDate): ServerStatusDetailResDto {
        val now = LocalDateTime.now(clock)
        val today = now.toLocalDate()
        if (date.isAfter(today) || date.isBefore(today.minusDays(ServerStatusRetention.HISTORY_DAYS - 1))) {
            throw ExpectedException("조회할 수 없는 날짜입니다.", HttpStatus.BAD_REQUEST)
        }

        val from = date.atStartOfDay()
        val to = from.plusDays(1)
        val hourlyByServer = hourlyServerStatusReader.read(from, to, now).groupBy { it.serverType }
        val changesByServer = serverStatusChangeJpaRepository.findAllChangedBetween(from, to).groupBy { it.serverType }

        val servers =
            ServerType.entries.map { serverType ->
                val hourly = hourlyByServer[serverType].orEmpty()
                val hourlyByHour = hourly.associateBy { it.hourStart.hour }
                ServerHourlyStatusResDto(
                    serverType = serverType,
                    serverName = serverType.displayName,
                    status = ServerStatus.mostSevereOf(hourly.map { it.status }),
                    uptime = HourlyServerStatus.uptimeOf(hourly),
                    hours =
                        (0 until HOURS_PER_DAY).map { hour ->
                            val status = hourlyByHour[hour]
                            HourlyStatusResDto(
                                hour = hour,
                                status = status?.status ?: ServerStatus.NO_DATA,
                                uptime = status?.uptime,
                                averageResponseTimeMs = status?.avgResponseTimeMs,
                            )
                        },
                    changes =
                        changesByServer[serverType].orEmpty().map {
                            ServerStatusChangeResDto(
                                changedAt = it.changedAt,
                                previousStatus = it.previousStatus,
                                currentStatus = it.currentStatus,
                            )
                        },
                )
            }

        return ServerStatusDetailResDto(date = date, servers = servers)
    }

    companion object {
        private const val HOURS_PER_DAY = 24
    }
}
