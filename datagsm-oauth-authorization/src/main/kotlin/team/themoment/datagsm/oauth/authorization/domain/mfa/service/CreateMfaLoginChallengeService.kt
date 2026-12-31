package team.themoment.datagsm.oauth.authorization.domain.mfa.service

import team.themoment.datagsm.common.domain.mfa.dto.request.CreateMfaLoginChallengeReqDto
import team.themoment.datagsm.common.domain.mfa.dto.response.MfaChallengeResDto

interface CreateMfaLoginChallengeService {
    fun execute(reqDto: CreateMfaLoginChallengeReqDto): MfaChallengeResDto
}
