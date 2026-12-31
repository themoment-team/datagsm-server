package team.themoment.datagsm.oauth.authorization.domain.mfa.service.impl

import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import team.themoment.datagsm.common.domain.account.repository.AccountJpaRepository
import team.themoment.datagsm.common.domain.mfa.repository.PasskeyJpaRepository
import team.themoment.datagsm.oauth.authorization.domain.mfa.component.MfaGuard
import team.themoment.datagsm.oauth.authorization.domain.mfa.service.DeletePasskeyService
import team.themoment.datagsm.oauth.authorization.global.security.authentication.principal.OauthUserPrincipal
import team.themoment.datagsm.oauth.authorization.global.service.EmailSenderService
import team.themoment.datagsm.oauth.authorization.global.template.EmailTemplate
import team.themoment.sdk.exception.ExpectedException

@Service
class DeletePasskeyServiceImpl(
    private val mfaGuard: MfaGuard,
    private val accountJpaRepository: AccountJpaRepository,
    private val passkeyJpaRepository: PasskeyJpaRepository,
    private val emailSenderService: EmailSenderService,
) : DeletePasskeyService {
    @Transactional
    override fun execute(
        principal: OauthUserPrincipal,
        passkeyId: Long,
    ) {
        mfaGuard.require(principal)
        val account =
            accountJpaRepository
                .findByEmail(principal.email)
                .orElseThrow { ExpectedException("계정을 찾을 수 없습니다.", HttpStatus.NOT_FOUND) }
        val passkey =
            passkeyJpaRepository
                .findByIdAndAccountId(passkeyId, requireNotNull(account.id))
                .orElseThrow { ExpectedException("패스키를 찾을 수 없습니다.", HttpStatus.NOT_FOUND) }

        passkeyJpaRepository.delete(passkey)
        emailSenderService.sendEmail(account.email, EmailTemplate.PASSKEY_DELETED)
    }
}
