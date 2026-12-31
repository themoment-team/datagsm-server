package team.themoment.datagsm.oauth.authorization.domain.mfa.service.impl

import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import team.themoment.datagsm.common.domain.account.repository.AccountJpaRepository
import team.themoment.datagsm.common.domain.mfa.dto.response.MfaResDto
import team.themoment.datagsm.common.domain.mfa.dto.response.PasskeyResDto
import team.themoment.datagsm.common.domain.mfa.entity.constant.MfaMethod
import team.themoment.datagsm.common.domain.mfa.repository.PasskeyJpaRepository
import team.themoment.datagsm.oauth.authorization.domain.mfa.service.QueryMfaService
import team.themoment.datagsm.oauth.authorization.global.security.authentication.principal.OauthUserPrincipal
import team.themoment.sdk.exception.ExpectedException

@Service
class QueryMfaServiceImpl(
    private val accountJpaRepository: AccountJpaRepository,
    private val passkeyJpaRepository: PasskeyJpaRepository,
) : QueryMfaService {
    @Transactional(readOnly = true)
    override fun execute(principal: OauthUserPrincipal): MfaResDto {
        val account =
            accountJpaRepository
                .findByEmail(principal.email)
                .orElseThrow { ExpectedException("계정을 찾을 수 없습니다.", HttpStatus.NOT_FOUND) }
        val passkeys = passkeyJpaRepository.findAllByAccountId(requireNotNull(account.id))

        return MfaResDto(
            method = if (passkeys.isEmpty()) MfaMethod.EMAIL else MfaMethod.PASSKEY,
            passkeys = passkeys.map(PasskeyResDto::from),
        )
    }
}
