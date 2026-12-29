package team.themoment.datagsm.web.domain.auth.service

import team.themoment.datagsm.common.domain.auth.dto.request.ModifyApiKeyScopesReqDto
import team.themoment.datagsm.common.domain.auth.dto.response.ApiKeyResDto

interface ModifyApiKeyScopesByIdService {
    fun execute(
        apiKeyId: Long,
        reqDto: ModifyApiKeyScopesReqDto,
    ): ApiKeyResDto
}
