package team.themoment.datagsm.oauth.authorization.domain.mfa.service.impl

import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import team.themoment.datagsm.common.domain.account.repository.AccountJpaRepository
import team.themoment.datagsm.common.domain.mfa.dto.request.RegisterPasskeyReqDto
import team.themoment.datagsm.common.domain.mfa.dto.response.PasskeyResDto
import team.themoment.datagsm.common.domain.mfa.entity.constant.MfaChallengePurpose
import team.themoment.datagsm.common.domain.mfa.repository.PasskeyJpaRepository
import team.themoment.datagsm.oauth.authorization.domain.mfa.component.MfaChallengeManager
import team.themoment.datagsm.oauth.authorization.domain.mfa.component.PasskeyAuthenticator
import team.themoment.datagsm.oauth.authorization.domain.mfa.service.RegisterPasskeyService
import team.themoment.datagsm.oauth.authorization.global.security.authentication.principal.OauthUserPrincipal
import team.themoment.datagsm.oauth.authorization.global.service.EmailSenderService
import team.themoment.datagsm.oauth.authorization.global.template.EmailTemplate
import team.themoment.sdk.exception.ExpectedException

@Service
class RegisterPasskeyServiceImpl(
    private val accountJpaRepository: AccountJpaRepository,
    private val passkeyJpaRepository: PasskeyJpaRepository,
    private val passkeyAuthenticator: PasskeyAuthenticator,
    private val mfaChallengeManager: MfaChallengeManager,
    private val emailSenderService: EmailSenderService,
) : RegisterPasskeyService {
    // 증표가 있어야 받을 수 있는 등록용 챌린지를 확인하므로, 여기서 증표를 다시 요구하지 않는다.
    @Transactional
    override fun execute(
        principal: OauthUserPrincipal,
        reqDto: RegisterPasskeyReqDto,
    ): PasskeyResDto {
        val challenge =
            mfaChallengeManager.get(
                id = reqDto.challengeId,
                purpose = MfaChallengePurpose.PASSKEY_REGISTRATION,
                email = principal.email,
                boundTokenHash = principal.accessTokenHash,
            )
        val account =
            accountJpaRepository
                .findByEmail(principal.email)
                .orElseThrow { ExpectedException("계정을 찾을 수 없습니다.", HttpStatus.NOT_FOUND) }

        // 저장한 뒤에 소비하면 동시에 들어온 같은 요청이 credential_id 중복으로 500이 된다.
        mfaChallengeManager.consume(challenge)
        val record = passkeyAuthenticator.register(account, challenge.secret, reqDto.label, reqDto.credential)
        val passkey = passkeyJpaRepository.findByCredentialId(record.credentialId.bytes).orElseThrow()

        emailSenderService.sendEmail(account.email, EmailTemplate.PASSKEY_REGISTERED)
        return PasskeyResDto.from(passkey)
    }
}
