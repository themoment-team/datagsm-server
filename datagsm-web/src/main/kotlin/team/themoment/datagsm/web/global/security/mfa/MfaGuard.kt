package team.themoment.datagsm.web.global.security.mfa

import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import team.themoment.datagsm.common.domain.mfa.repository.MfaProofRedisRepository
import team.themoment.datagsm.web.global.data.MfaEnvironment
import team.themoment.datagsm.web.global.security.provider.CurrentUserProvider
import team.themoment.sdk.exception.ExpectedException

@Component
class MfaGuard(
    private val mfaEnvironment: MfaEnvironment,
    private val currentUserProvider: CurrentUserProvider,
    private val mfaProofRedisRepository: MfaProofRedisRepository,
) {
    fun require() {
        if (!mfaEnvironment.enabled) return

        if (!mfaProofRedisRepository.exists(currentUserProvider.getAuthentication().principal.accessTokenHash)) {
            throw ExpectedException("추가 인증이 필요합니다.", HttpStatus.PRECONDITION_REQUIRED)
        }
    }
}
