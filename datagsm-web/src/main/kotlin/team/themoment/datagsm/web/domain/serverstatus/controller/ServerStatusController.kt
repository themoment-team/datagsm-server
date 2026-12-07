package team.themoment.datagsm.web.domain.serverstatus.controller

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.format.annotation.DateTimeFormat
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.ModelAttribute
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import team.themoment.datagsm.common.domain.serverstatus.dto.request.QueryServerIncidentReqDto
import team.themoment.datagsm.common.domain.serverstatus.dto.response.ServerIncidentListResDto
import team.themoment.datagsm.common.domain.serverstatus.dto.response.ServerStatusDailyListResDto
import team.themoment.datagsm.common.domain.serverstatus.dto.response.ServerStatusDetailResDto
import team.themoment.datagsm.web.domain.serverstatus.service.QueryDailyServerStatusService
import team.themoment.datagsm.web.domain.serverstatus.service.QueryServerIncidentService
import team.themoment.datagsm.web.domain.serverstatus.service.QueryServerStatusDetailService
import java.time.LocalDate

@Tag(name = "Server Status", description = "서버 상태 이력 API")
@RestController
@RequestMapping("/v1/server-status")
class ServerStatusController(
    private val queryDailyServerStatusService: QueryDailyServerStatusService,
    private val queryServerStatusDetailService: QueryServerStatusDetailService,
    private val queryServerIncidentService: QueryServerIncidentService,
) {
    @Operation(
        summary = "최근 90일 서버별 일별 상태 조회",
        description =
            "오늘을 포함한 최근 90일 동안 서버별 날짜 상태와 가동률을 조회합니다. " +
                "하루의 대표 상태는 장애 > 배포 중 > 정상 > 기록 없음 순으로 우선합니다.",
    )
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "조회 성공"),
            ApiResponse(responseCode = "401", description = "인증 실패", content = [Content()]),
        ],
    )
    @GetMapping("/daily")
    fun getDailyServerStatus(): ServerStatusDailyListResDto = queryDailyServerStatusService.execute()

    @Operation(
        summary = "특정 날짜의 서버별 상태 조회",
        description =
            "특정 날짜의 서버별 시간대 상태(0~23시)와 상태 변경 기록을 조회합니다. 최근 90일 안의 날짜만 조회할 수 있습니다. " +
                "서버가 매일 꺼지는 02:00~08:00은 기록 없음으로 표시합니다.",
    )
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "조회 성공"),
            ApiResponse(responseCode = "400", description = "조회할 수 없는 날짜", content = [Content()]),
            ApiResponse(responseCode = "401", description = "인증 실패", content = [Content()]),
        ],
    )
    @GetMapping("/daily/{date}")
    fun getServerStatusDetail(
        @Parameter(description = "조회 날짜 (YYYY-MM-DD)", example = "2026-12-05")
        @PathVariable
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        date: LocalDate,
    ): ServerStatusDetailResDto = queryServerStatusDetailService.execute(date)

    @Operation(summary = "최근 장애 목록 조회", description = "최근 90일 동안의 장애를 최근 순으로 조회합니다.")
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "조회 성공"),
            ApiResponse(responseCode = "400", description = "잘못된 요청 (검증 실패)", content = [Content()]),
            ApiResponse(responseCode = "401", description = "인증 실패", content = [Content()]),
        ],
    )
    @GetMapping("/incidents")
    fun getServerIncidents(
        @Valid @ModelAttribute queryReq: QueryServerIncidentReqDto,
    ): ServerIncidentListResDto = queryServerIncidentService.execute(queryReq)
}
