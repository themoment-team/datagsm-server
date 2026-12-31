package team.themoment.datagsm.oauth.authorization.domain.mfa.service.impl

import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import team.themoment.datagsm.common.domain.account.repository.AccountJpaRepository
import team.themoment.datagsm.common.domain.mfa.dto.request.VerifyMfaChallengeReqDto
import team.themoment.datagsm.common.domain.mfa.entity.constant.MfaChallengePurpose
import team.themoment.datagsm.common.domain.mfa.repository.MfaProofRedisRepository
import team.themoment.datagsm.oauth.authorization.domain.mfa.component.MfaAuthenticator
import team.themoment.datagsm.oauth.authorization.domain.mfa.service.VerifyMfaChallengeService
import team.themoment.datagsm.oauth.authorization.global.security.authentication.principal.OauthUserPrincipal
import team.themoment.sdk.exception.ExpectedException

@Service
class VerifyMfaChallengeServiceImpl(
    private val accountJpaRepository: AccountJpaRepository,
    private val mfaAuthenticator: MfaAuthenticator,
    private val mfaProofRedisRepository: MfaProofRedisRepository,
) : VerifyMfaChallengeService {
    @Transactional
    override fun execute(
        principal: OauthUserPrincipal,
        reqDto: VerifyMfaChallengeReqDto,
    ) {
        val account =
            accountJpaRepository
                .findByEmail(principal.email)
                .orElseThrow { ExpectedException("계정을 찾을 수 없습니다.", HttpStatus.NOT_FOUND) }

        mfaAuthenticator.verify(
            account = account,
            purpose = MfaChallengePurpose.STEP_UP,
            boundTokenHash = principal.accessTokenHash,
            challengeId = reqDto.challengeId,
            code = reqDto.code,
            credential = reqDto.credential,
        )
        mfaProofRedisRepository.save(principal.accessTokenHash, principal.email)
    }
}
