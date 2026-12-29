package team.themoment.datagsm.web.domain.auth.service.impl

import org.springframework.data.repository.findByIdOrNull
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import team.themoment.datagsm.common.domain.account.entity.constant.AccountRole
import team.themoment.datagsm.common.domain.auth.dto.request.ModifyApiKeyScopesReqDto
import team.themoment.datagsm.common.domain.auth.dto.response.ApiKeyResDto
import team.themoment.datagsm.common.domain.auth.entity.constant.ApiKeyScope
import team.themoment.datagsm.common.domain.auth.repository.ApiKeyJpaRepository
import team.themoment.datagsm.web.domain.auth.service.ModifyApiKeyScopesByIdService
import team.themoment.sdk.exception.ExpectedException
import team.themoment.sdk.logging.logger.logger
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

@Service
class ModifyApiKeyScopesByIdServiceImpl(
    private val apiKeyJpaRepository: ApiKeyJpaRepository,
) : ModifyApiKeyScopesByIdService {
    @Transactional
    override fun execute(
        apiKeyId: Long,
        reqDto: ModifyApiKeyScopesReqDto,
    ): ApiKeyResDto {
        val apiKey =
            apiKeyJpaRepository.findByIdOrNull(apiKeyId)
                ?: throw ExpectedException("API 키를 찾을 수 없습니다.", HttpStatus.NOT_FOUND)

        // 요청한 관리자가 아니라 키를 발급한 계정의 역할을 기준으로 해야 소유자가 이후에도 키를 갱신할 수 있다
        val isAdminKey = apiKey.account.role in setOf(AccountRole.ADMIN, AccountRole.ROOT)
        val validScopes = if (isAdminKey) ApiKeyScope.getAllScopes() else ApiKeyScope.USER_ALLOWED_SCOPES
        if (!validScopes.containsAll(reqDto.scopes)) {
            throw ExpectedException("API 키를 발급한 계정에 허용되지 않는 권한 범위입니다.", HttpStatus.BAD_REQUEST)
        }

        val now = LocalDateTime.now()
        apiKey.updateScopes(reqDto.scopes)
        apiKey.updatedAt = now
        logger().info("Modified API key scopes for apiKeyId {} scopes {}", apiKeyId, reqDto.scopes.joinToString(","))

        return ApiKeyResDto(
            id = apiKey.id!!,
            apiKey = apiKey.maskedValue,
            expiresAt = apiKey.expiresAt,
            expiresInDays = maxOf(0L, ChronoUnit.DAYS.between(now, apiKey.expiresAt)),
            scopes = apiKey.scopes,
            description = apiKey.description,
        )
    }
}
