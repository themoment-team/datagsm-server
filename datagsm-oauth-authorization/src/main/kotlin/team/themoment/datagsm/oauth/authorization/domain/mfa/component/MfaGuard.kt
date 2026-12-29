package team.themoment.datagsm.oauth.authorization.domain.mfa.component

import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import team.themoment.datagsm.common.domain.mfa.repository.MfaProofRedisRepository
import team.themoment.datagsm.oauth.authorization.global.security.authentication.principal.OauthUserPrincipal
import team.themoment.sdk.exception.ExpectedException

@Component
class MfaGuard(
    private val mfaProofRedisRepository: MfaProofRedisRepository,
) {
    fun require(principal: OauthUserPrincipal) {
        if (!mfaProofRedisRepository.exists(principal.accessTokenHash)) {
            throw ExpectedException("추가 인증이 필요합니다.", HttpStatus.PRECONDITION_REQUIRED)
        }
    }
}
