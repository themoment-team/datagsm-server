package team.themoment.datagsm.oauth.authorization.domain.mfa.service.impl

import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import team.themoment.datagsm.common.domain.account.repository.AccountJpaRepository
import team.themoment.datagsm.common.domain.mfa.dto.request.VerifyMfaChallengeReqDto
import team.themoment.datagsm.common.domain.mfa.entity.constant.MfaChallengePurpose
import team.themoment.datagsm.common.domain.mfa.entity.constant.MfaMethod
import team.themoment.datagsm.common.domain.mfa.repository.MfaProofRedisRepository
import team.themoment.datagsm.oauth.authorization.domain.mfa.component.MfaChallengeManager
import team.themoment.datagsm.oauth.authorization.domain.mfa.component.PasskeyAuthenticator
import team.themoment.datagsm.oauth.authorization.domain.mfa.service.VerifyMfaChallengeService
import team.themoment.datagsm.oauth.authorization.global.security.annotation.PasswordResetRateLimitType
import team.themoment.datagsm.oauth.authorization.global.security.annotation.PasswordResetRateLimited
import team.themoment.datagsm.oauth.authorization.global.security.authentication.principal.OauthUserPrincipal
import team.themoment.datagsm.oauth.authorization.global.security.service.PasswordResetRateLimitService
import team.themoment.sdk.exception.ExpectedException

@Service
class VerifyMfaChallengeServiceImpl(
    private val accountJpaRepository: AccountJpaRepository,
    private val passkeyAuthenticator: PasskeyAuthenticator,
    private val mfaChallengeManager: MfaChallengeManager,
    private val mfaProofRedisRepository: MfaProofRedisRepository,
    private val passwordResetRateLimitService: PasswordResetRateLimitService,
) : VerifyMfaChallengeService {
    @PasswordResetRateLimited(type = PasswordResetRateLimitType.MFA_VERIFY)
    @Transactional
    override fun execute(
        principal: OauthUserPrincipal,
        reqDto: VerifyMfaChallengeReqDto,
    ) {
        val challenge =
            mfaChallengeManager.get(
                id = reqDto.challengeId,
                purpose = MfaChallengePurpose.STEP_UP,
                email = principal.email,
                boundTokenHash = principal.accessTokenHash,
            )

        when (challenge.method) {
            MfaMethod.EMAIL ->
                if (reqDto.code != challenge.secret) {
                    throw ExpectedException("인증 코드가 일치하지 않습니다.", HttpStatus.BAD_REQUEST)
                }
            MfaMethod.PASSKEY -> verifyPasskey(principal, challenge.secret, reqDto.credential)
        }

        mfaChallengeManager.consume(challenge)
        mfaProofRedisRepository.save(principal.accessTokenHash, principal.email)
        // 성공한 시도까지 세면 정상 사용자가 인증을 반복하다 막힌다.
        passwordResetRateLimitService.refund(principal.email, PasswordResetRateLimitType.MFA_VERIFY)
    }

    private fun verifyPasskey(
        principal: OauthUserPrincipal,
        challenge: String,
        credential: Map<String, Any?>?,
    ) {
        if (credential == null) {
            throw ExpectedException("패스키 인증 정보가 필요합니다.", HttpStatus.BAD_REQUEST)
        }
        val account =
            accountJpaRepository
                .findByEmail(principal.email)
                .orElseThrow { ExpectedException("계정을 찾을 수 없습니다.", HttpStatus.NOT_FOUND) }
        passkeyAuthenticator.authenticate(account, challenge, credential)
    }
}
