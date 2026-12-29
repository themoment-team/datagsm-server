package team.themoment.datagsm.oauth.authorization.domain.mfa.service.impl

import org.springframework.data.repository.findByIdOrNull
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import team.themoment.datagsm.common.domain.account.repository.AccountJpaRepository
import team.themoment.datagsm.common.domain.mfa.dto.request.VerifyMfaLoginReqDto
import team.themoment.datagsm.common.domain.mfa.dto.response.MfaLoginResDto
import team.themoment.datagsm.common.domain.mfa.entity.constant.MfaChallengePurpose
import team.themoment.datagsm.common.domain.mfa.repository.MfaLoginRedisRepository
import team.themoment.datagsm.common.domain.oauth.repository.OauthAuthorizeStateRedisRepository
import team.themoment.datagsm.common.global.security.util.OpaqueTokenHashUtil
import team.themoment.datagsm.oauth.authorization.domain.mfa.component.MfaAuthenticator
import team.themoment.datagsm.oauth.authorization.domain.mfa.service.VerifyMfaLoginService
import team.themoment.datagsm.oauth.authorization.domain.oauth.component.OauthLoginCompleter
import team.themoment.sdk.exception.ExpectedException

@Service
class VerifyMfaLoginServiceImpl(
    private val mfaLoginRedisRepository: MfaLoginRedisRepository,
    private val oauthAuthorizeStateRedisRepository: OauthAuthorizeStateRedisRepository,
    private val accountJpaRepository: AccountJpaRepository,
    private val mfaAuthenticator: MfaAuthenticator,
    private val oauthLoginCompleter: OauthLoginCompleter,
) : VerifyMfaLoginService {
    @Transactional
    override fun execute(reqDto: VerifyMfaLoginReqDto): MfaLoginResDto {
        val login = mfaLoginRedisRepository.findByIdOrNull(reqDto.token) ?: throw loginExpired()
        val stateEntity = oauthAuthorizeStateRedisRepository.findByIdOrNull(login.stateToken) ?: throw loginExpired()
        val account = accountJpaRepository.findByEmail(login.email).orElseThrow { loginExpired() }

        mfaAuthenticator.verify(
            account = account,
            purpose = MfaChallengePurpose.LOGIN,
            boundTokenHash = OpaqueTokenHashUtil.hash(login.token),
            challengeId = reqDto.challengeId,
            code = reqDto.code,
            credential = reqDto.credential,
        )
        val redirectUrl = oauthLoginCompleter.complete(account, stateEntity, login.studentData, reqDto.trustDevice)
        mfaLoginRedisRepository.deleteById(login.token)

        return MfaLoginResDto(redirectUrl)
    }

    private fun loginExpired() = ExpectedException("로그인 시간이 만료되었습니다. 다시 로그인해주세요.", HttpStatus.UNAUTHORIZED)
}
