package team.themoment.datagsm.common.domain.client.dto.response

import io.swagger.v3.oas.annotations.media.Schema
import java.time.Instant

data class ClientUsageResDto(
    @field:Schema(description = "OAuth 클라이언트 ID")
    val clientId: String,
    @field:Schema(description = "조회 기간", example = "24h")
    val period: String,
    @field:Schema(description = "시계열 구간 길이", example = "1h")
    val bucketSize: String,
    @field:Schema(description = "조회 시작 시각(포함)")
    val from: Instant,
    @field:Schema(description = "조회 종료 시각(제외)")
    val to: Instant,
    @field:Schema(description = "집계한 UserInfo 요청 수")
    val totalRequests: Long,
    @field:Schema(description = "HTTP 4xx 또는 5xx 응답 수")
    val errorRequests: Long,
    @field:Schema(description = "관측된 최대 요청 한도 소진율(%). 측정값이 없으면 null입니다.")
    val peakUsagePercent: Double?,
    @field:Schema(description = "집계한 요청 중 오류 비율(%)")
    val errorRatePercent: Double,
    @field:Schema(description = "전체 구간에 미복구 집계 실패가 기록되지 않았는지 여부")
    val hasFullCoverage: Boolean,
    @field:Schema(description = "시간순 구간별 요청 수")
    val series: List<ClientUsagePointResDto>,
)

data class ClientUsagePointResDto(
    @field:Schema(description = "구간 시작 시각(포함)")
    val from: Instant,
    @field:Schema(description = "구간 종료 시각(제외)")
    val to: Instant,
    @field:Schema(description = "구간에 집계한 요청 수")
    val totalRequests: Long,
    @field:Schema(description = "구간에 미복구 집계 실패가 기록되지 않았는지 여부")
    val hasFullCoverage: Boolean,
)
