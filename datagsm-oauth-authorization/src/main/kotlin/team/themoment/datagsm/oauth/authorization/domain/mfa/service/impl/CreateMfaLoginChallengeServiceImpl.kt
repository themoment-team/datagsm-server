package team.themoment.datagsm.oauth.authorization.domain.mfa.service.impl

import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import team.themoment.datagsm.common.domain.account.repository.AccountJpaRepository
import team.themoment.datagsm.common.domain.mfa.dto.request.CreateMfaLoginChallengeReqDto
import team.themoment.datagsm.common.domain.mfa.dto.response.MfaChallengeResDto
import team.themoment.datagsm.common.domain.mfa.entity.constant.MfaChallengePurpose
import team.themoment.datagsm.common.domain.mfa.repository.MfaLoginRedisRepository
import team.themoment.datagsm.common.global.security.util.OpaqueTokenHashUtil
import team.themoment.datagsm.oauth.authorization.domain.mfa.component.MfaAuthenticator
import team.themoment.datagsm.oauth.authorization.domain.mfa.service.CreateMfaLoginChallengeService
import team.themoment.datagsm.oauth.authorization.global.template.EmailTemplate
import team.themoment.sdk.exception.ExpectedException

@Service
class CreateMfaLoginChallengeServiceImpl(
    private val mfaLoginRedisRepository: MfaLoginRedisRepository,
    private val accountJpaRepository: AccountJpaRepository,
    private val mfaAuthenticator: MfaAuthenticator,
) : CreateMfaLoginChallengeService {
    @Transactional(readOnly = true)
    override fun execute(reqDto: CreateMfaLoginChallengeReqDto): MfaChallengeResDto {
        val account =
            mfaLoginRedisRepository
                .findById(reqDto.token)
                .flatMap { accountJpaRepository.findByEmail(it.email) }
                .orElseThrow { ExpectedException("로그인 시간이 만료되었습니다. 다시 로그인해주세요.", HttpStatus.UNAUTHORIZED) }

        return mfaAuthenticator.request(
            account = account,
            purpose = MfaChallengePurpose.LOGIN,
            boundTokenHash = OpaqueTokenHashUtil.hash(reqDto.token),
            emailTemplate = EmailTemplate.MFA_LOGIN,
        )
    }
}
