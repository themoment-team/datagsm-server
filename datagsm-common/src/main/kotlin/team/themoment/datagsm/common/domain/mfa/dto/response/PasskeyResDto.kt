package team.themoment.datagsm.common.domain.mfa.dto.response

import io.swagger.v3.oas.annotations.media.Schema
import team.themoment.datagsm.common.domain.mfa.entity.PasskeyJpaEntity
import java.time.LocalDateTime

data class PasskeyResDto(
    @field:Schema(description = "패스키 ID", example = "1")
    val id: Long,
    @field:Schema(description = "패스키 이름", example = "내 맥북")
    val label: String,
    @field:Schema(description = "등록 시각")
    val createdAt: LocalDateTime,
    @field:Schema(description = "마지막으로 인증에 사용한 시각. 사용한 적이 없으면 null입니다.")
    val lastUsedAt: LocalDateTime?,
) {
    companion object {
        fun from(passkey: PasskeyJpaEntity): PasskeyResDto =
            PasskeyResDto(
                id = requireNotNull(passkey.id),
                label = passkey.label,
                createdAt = requireNotNull(passkey.createdAt),
                lastUsedAt = passkey.lastUsedAt,
            )
    }
}
