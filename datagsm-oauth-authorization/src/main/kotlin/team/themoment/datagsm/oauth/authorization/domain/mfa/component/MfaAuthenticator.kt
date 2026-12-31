package team.themoment.datagsm.oauth.authorization.domain.mfa.component

import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import team.themoment.datagsm.common.domain.account.entity.AccountJpaEntity
import team.themoment.datagsm.common.domain.mfa.dto.response.MfaChallengeResDto
import team.themoment.datagsm.common.domain.mfa.entity.constant.MfaChallengePurpose
import team.themoment.datagsm.common.domain.mfa.entity.constant.MfaMethod
import team.themoment.datagsm.common.domain.mfa.repository.PasskeyJpaRepository
import team.themoment.datagsm.oauth.authorization.global.security.annotation.PasswordResetRateLimitType
import team.themoment.datagsm.oauth.authorization.global.security.service.PasswordResetRateLimitService
import team.themoment.datagsm.oauth.authorization.global.service.EmailSenderService
import team.themoment.datagsm.oauth.authorization.global.template.EmailTemplate
import team.themoment.datagsm.oauth.authorization.global.util.EmailCodeGenerator
import team.themoment.sdk.exception.ExpectedException

/**
 * 추가 인증의 요청과 검증. 중요 작업과 로그인이 같은 규칙을 쓰도록 한곳에 모은다.
 */
@Component
class MfaAuthenticator(
    private val passkeyJpaRepository: PasskeyJpaRepository,
    private val passkeyAuthenticator: PasskeyAuthenticator,
    private val mfaChallengeManager: MfaChallengeManager,
    private val passwordResetRateLimitService: PasswordResetRateLimitService,
    private val emailSenderService: EmailSenderService,
) {
    // 패스키가 있는데 이메일도 허용하면 메일함 탈취만으로 패스키를 우회할 수 있어, 수단은 서버가 정한다.
    fun request(
        account: AccountJpaEntity,
        purpose: MfaChallengePurpose,
        boundTokenHash: String,
        emailTemplate: EmailTemplate,
    ): MfaChallengeResDto {
        requestPasskey(account, purpose, boundTokenHash)?.let { return it }

        val sendLimit =
            if (purpose == MfaChallengePurpose.LOGIN) PasswordResetRateLimitType.MFA_LOGIN_SEND else PasswordResetRateLimitType.MFA_SEND
        if (!passwordResetRateLimitService.tryConsume(account.email, sendLimit).consumed) {
            throw ExpectedException("인증 코드 발송 횟수를 초과했습니다. 잠시 후 다시 시도해주세요.", HttpStatus.TOO_MANY_REQUESTS)
        }
        val code = EmailCodeGenerator.generate()
        val challenge = mfaChallengeManager.create(purpose, MfaMethod.EMAIL, account.email, boundTokenHash, code)
        emailSenderService.sendEmail(account.email, emailTemplate, code)
        return MfaChallengeResDto(challengeId = challenge.id, method = challenge.method, publicKey = null)
    }

    /** 등록된 패스키가 없으면 null을 반환한다. */
    fun requestPasskey(
        account: AccountJpaEntity,
        purpose: MfaChallengePurpose,
        boundTokenHash: String,
    ): MfaChallengeResDto? {
        if (!passkeyJpaRepository.existsByAccountId(requireNotNull(account.id))) return null

        val secret = passkeyAuthenticator.generateChallenge()
        val challenge = mfaChallengeManager.create(purpose, MfaMethod.PASSKEY, account.email, boundTokenHash, secret)
        return MfaChallengeResDto(
            challengeId = challenge.id,
            method = challenge.method,
            publicKey = passkeyAuthenticator.createAuthenticationOptions(account, secret),
        )
    }

    fun verify(
        account: AccountJpaEntity,
        purpose: MfaChallengePurpose,
        boundTokenHash: String,
        challengeId: String,
        code: String?,
        credential: Map<String, Any?>?,
    ) {
        val verifyLimit =
            when (purpose) {
                MfaChallengePurpose.LOGIN -> PasswordResetRateLimitType.MFA_LOGIN_VERIFY
                MfaChallengePurpose.PASSWORD_RESET -> PasswordResetRateLimitType.MFA_PASSWORD_RESET_VERIFY
                else -> PasswordResetRateLimitType.MFA_VERIFY
            }
        if (!passwordResetRateLimitService.tryConsume(account.email, verifyLimit).consumed) {
            throw ExpectedException("추가 인증 시도 횟수를 초과했습니다. 잠시 후 다시 시도해주세요.", HttpStatus.TOO_MANY_REQUESTS)
        }
        val challenge = mfaChallengeManager.get(challengeId, purpose, account.email, boundTokenHash)

        when (challenge.method) {
            MfaMethod.EMAIL -> verifyEmailCode(account, challenge.secret, code)
            MfaMethod.PASSKEY ->
                passkeyAuthenticator.authenticate(
                    account,
                    challenge.secret,
                    credential ?: throw ExpectedException("패스키 인증 정보가 필요합니다.", HttpStatus.BAD_REQUEST),
                )
        }

        mfaChallengeManager.consume(challenge)
        // 성공한 시도까지 세면 정상 사용자가 인증을 반복하다 막힌다.
        passwordResetRateLimitService.refund(account.email, verifyLimit)
    }

    private fun verifyEmailCode(
        account: AccountJpaEntity,
        secret: String,
        code: String?,
    ) {
        // 코드를 받은 뒤 패스키를 등록했다면 그때부터는 패스키로만 인증해야 한다.
        if (passkeyJpaRepository.existsByAccountId(requireNotNull(account.id))) {
            throw ExpectedException("만료되었거나 유효하지 않은 인증 요청입니다.", HttpStatus.NOT_FOUND)
        }
        if (code != secret) {
            throw ExpectedException("인증 코드가 일치하지 않습니다.", HttpStatus.BAD_REQUEST)
        }
    }
}
