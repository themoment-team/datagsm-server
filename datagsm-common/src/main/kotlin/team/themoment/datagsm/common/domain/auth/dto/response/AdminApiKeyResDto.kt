package team.themoment.datagsm.common.domain.auth.dto.response

import io.swagger.v3.oas.annotations.media.Schema
import java.time.LocalDateTime

data class AdminApiKeyResDto(
    @field:Schema(description = "API 키 ID", example = "1")
    val id: Long,
    @field:Schema(description = "API 키를 발급한 계정 ID", example = "1")
    val accountId: Long,
    @field:Schema(description = "API 키를 발급한 계정 이메일", example = "s24001@gsm.hs.kr")
    val accountEmail: String,
    @field:Schema(description = "마스킹된 API 키", example = "550e8400-****-****-****-********0000")
    val apiKey: String,
    @field:Schema(description = "API 키 만료일시", example = "2024-12-31T23:59:59")
    val expiresAt: LocalDateTime,
    @field:Schema(description = "만료까지 남은 일수 (이미 만료된 경우 0)", example = "30")
    val expiresInDays: Long,
    @field:Schema(description = "API 키 권한 범위 목록", example = "[\"student:read\", \"club:*\"]")
    val scopes: Set<String>,
    @field:Schema(description = "API 키 설명", example = "프론트엔드 개발용 API 키", nullable = true)
    val description: String? = null,
)
