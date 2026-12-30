package team.themoment.datagsm.common.domain.auth.dto.response

import io.swagger.v3.oas.annotations.media.Schema
import team.themoment.datagsm.common.domain.client.dto.response.ClientUsagePointResDto
import java.time.Instant

data class ApiKeyUsageResDto(
    @field:Schema(description = "API 키 ID")
    val apiKeyId: Long,
    @field:Schema(description = "조회 기간", example = "24h")
    val period: String,
    @field:Schema(description = "시계열 구간 길이", example = "1h")
    val bucketSize: String,
    @field:Schema(description = "조회 시작 시각(포함)")
    val from: Instant,
    @field:Schema(description = "조회 종료 시각(제외)")
    val to: Instant,
    @field:Schema(description = "집계한 OpenAPI 요청 수")
    val totalRequests: Long,
    @field:Schema(description = "HTTP 4xx 또는 5xx 응답 수")
    val errorRequests: Long,
    @field:Schema(description = "분당 한도 대비 차감된 요청의 최고 비율(%). 측정값이 없으면 null입니다.")
    val peakUsagePercent: Double?,
    @field:Schema(description = "집계한 요청 중 오류 비율(%)")
    val errorRatePercent: Double,
    @field:Schema(description = "전체 구간에 미복구 집계 실패가 기록되지 않았는지 여부")
    val hasFullCoverage: Boolean,
    @field:Schema(description = "시간순 구간별 요청 수")
    val series: List<ClientUsagePointResDto>,
)
