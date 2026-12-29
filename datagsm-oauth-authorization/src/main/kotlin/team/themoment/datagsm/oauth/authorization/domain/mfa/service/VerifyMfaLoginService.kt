package team.themoment.datagsm.oauth.authorization.domain.mfa.service

import team.themoment.datagsm.common.domain.mfa.dto.request.VerifyMfaLoginReqDto
import team.themoment.datagsm.common.domain.mfa.dto.response.MfaLoginResDto

interface VerifyMfaLoginService {
    fun execute(reqDto: VerifyMfaLoginReqDto): MfaLoginResDto
}
