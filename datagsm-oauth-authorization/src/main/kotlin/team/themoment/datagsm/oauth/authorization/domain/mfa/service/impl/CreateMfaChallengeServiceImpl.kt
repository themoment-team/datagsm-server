package team.themoment.datagsm.oauth.authorization.domain.mfa.service.impl

import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import team.themoment.datagsm.common.domain.account.repository.AccountJpaRepository
import team.themoment.datagsm.common.domain.mfa.dto.response.MfaChallengeResDto
import team.themoment.datagsm.common.domain.mfa.entity.constant.MfaChallengePurpose
import team.themoment.datagsm.common.domain.mfa.entity.constant.MfaMethod
import team.themoment.datagsm.common.domain.mfa.repository.PasskeyJpaRepository
import team.themoment.datagsm.oauth.authorization.domain.mfa.component.MfaChallengeManager
import team.themoment.datagsm.oauth.authorization.domain.mfa.component.PasskeyAuthenticator
import team.themoment.datagsm.oauth.authorization.domain.mfa.service.CreateMfaChallengeService
import team.themoment.datagsm.oauth.authorization.global.security.annotation.PasswordResetRateLimitType
import team.themoment.datagsm.oauth.authorization.global.security.authentication.principal.OauthUserPrincipal
import team.themoment.datagsm.oauth.authorization.global.security.service.PasswordResetRateLimitService
import team.themoment.datagsm.oauth.authorization.global.service.EmailSenderService
import team.themoment.datagsm.oauth.authorization.global.template.EmailTemplate
import team.themoment.datagsm.oauth.authorization.global.util.EmailCodeGenerator
import team.themoment.sdk.exception.ExpectedException

@Service
class CreateMfaChallengeServiceImpl(
    private val accountJpaRepository: AccountJpaRepository,
    private val passkeyJpaRepository: PasskeyJpaRepository,
    private val passkeyAuthenticator: PasskeyAuthenticator,
    private val mfaChallengeManager: MfaChallengeManager,
    private val passwordResetRateLimitService: PasswordResetRateLimitService,
    private val emailSenderService: EmailSenderService,
) : CreateMfaChallengeService {
    // 패스키가 있는데 이메일도 허용하면 메일함 탈취만으로 패스키를 우회할 수 있어, 수단은 서버가 정한다.
    @Transactional(readOnly = true)
    override fun execute(principal: OauthUserPrincipal): MfaChallengeResDto {
        val account =
            accountJpaRepository
                .findByEmail(principal.email)
                .orElseThrow { ExpectedException("계정을 찾을 수 없습니다.", HttpStatus.NOT_FOUND) }
        if (passkeyJpaRepository.existsByAccountId(requireNotNull(account.id))) {
            val secret = passkeyAuthenticator.generateChallenge()
            val challenge = createChallenge(principal, MfaMethod.PASSKEY, secret)
            return MfaChallengeResDto(
                challengeId = challenge.id,
                method = challenge.method,
                publicKey = passkeyAuthenticator.createAuthenticationOptions(account, secret),
            )
        }

        if (!passwordResetRateLimitService.tryConsume(principal.email, PasswordResetRateLimitType.MFA_SEND).consumed) {
            throw ExpectedException("인증 코드 발송 횟수를 초과했습니다. 잠시 후 다시 시도해주세요.", HttpStatus.TOO_MANY_REQUESTS)
        }
        val code = EmailCodeGenerator.generate()
        val challenge = createChallenge(principal, MfaMethod.EMAIL, code)
        emailSenderService.sendEmail(account.email, EmailTemplate.MFA, code)
        return MfaChallengeResDto(challengeId = challenge.id, method = challenge.method, publicKey = null)
    }

    private fun createChallenge(
        principal: OauthUserPrincipal,
        method: MfaMethod,
        secret: String,
    ) = mfaChallengeManager.create(
        purpose = MfaChallengePurpose.STEP_UP,
        method = method,
        email = principal.email,
        boundTokenHash = principal.accessTokenHash,
        secret = secret,
    )
}
