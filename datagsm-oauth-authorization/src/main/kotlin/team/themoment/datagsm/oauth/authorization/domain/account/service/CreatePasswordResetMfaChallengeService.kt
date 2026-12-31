package team.themoment.datagsm.oauth.authorization.domain.account.service

import team.themoment.datagsm.common.domain.account.dto.request.VerifyPasswordResetCodeReqDto
import team.themoment.datagsm.common.domain.mfa.dto.response.MfaChallengeResDto

interface CreatePasswordResetMfaChallengeService {
    fun execute(reqDto: VerifyPasswordResetCodeReqDto): MfaChallengeResDto
}
