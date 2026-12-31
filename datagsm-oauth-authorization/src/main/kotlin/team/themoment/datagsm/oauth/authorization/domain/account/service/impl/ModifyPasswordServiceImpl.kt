package team.themoment.datagsm.oauth.authorization.domain.account.service.impl

import org.springframework.http.HttpStatus
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Service
import team.themoment.datagsm.common.domain.account.dto.request.ChangePasswordReqDto
import team.themoment.datagsm.common.domain.account.repository.AccountJpaRepository
import team.themoment.datagsm.common.domain.account.repository.PasswordResetCodeRedisRepository
import team.themoment.datagsm.common.domain.mfa.entity.constant.MfaChallengePurpose
import team.themoment.datagsm.common.domain.mfa.repository.MfaLoginRedisRepository
import team.themoment.datagsm.common.domain.mfa.repository.PasskeyJpaRepository
import team.themoment.datagsm.common.domain.mfa.repository.TrustedDeviceRedisRepository
import team.themoment.datagsm.common.domain.oauth.repository.IdpSessionRedisRepository
import team.themoment.datagsm.common.domain.oauth.repository.OauthRefreshTokenRedisRepository
import team.themoment.datagsm.common.global.security.util.OpaqueTokenHashUtil
import team.themoment.datagsm.oauth.authorization.domain.account.service.ModifyPasswordService
import team.themoment.datagsm.oauth.authorization.domain.mfa.component.MfaAuthenticator
import team.themoment.datagsm.oauth.authorization.global.data.MfaEnvironment
import team.themoment.datagsm.oauth.authorization.global.security.annotation.PasswordResetRateLimitType
import team.themoment.datagsm.oauth.authorization.global.security.annotation.PasswordResetRateLimited
import team.themoment.datagsm.oauth.authorization.global.security.service.PasswordResetRateLimitService
import team.themoment.sdk.exception.ExpectedException

@Service
class ModifyPasswordServiceImpl(
    private val passwordResetCodeRedisRepository: PasswordResetCodeRedisRepository,
    private val accountJpaRepository: AccountJpaRepository,
    private val passwordEncoder: PasswordEncoder,
    private val oauthRefreshTokenRedisRepository: OauthRefreshTokenRedisRepository,
    private val idpSessionRedisRepository: IdpSessionRedisRepository,
    private val trustedDeviceRedisRepository: TrustedDeviceRedisRepository,
    private val mfaLoginRedisRepository: MfaLoginRedisRepository,
    private val passkeyJpaRepository: PasskeyJpaRepository,
    private val mfaAuthenticator: MfaAuthenticator,
    private val passwordResetRateLimitService: PasswordResetRateLimitService,
    private val mfaEnvironment: MfaEnvironment,
) : ModifyPasswordService {
    @PasswordResetRateLimited(type = PasswordResetRateLimitType.MODIFY_PASSWORD)
    override fun execute(reqDto: ChangePasswordReqDto) {
        val passwordResetCode =
            passwordResetCodeRedisRepository
                .findById(reqDto.email.lowercase())
                .orElseThrow { ExpectedException("인증 코드가 존재하지 않습니다.", HttpStatus.NOT_FOUND) }

        if (!passwordResetCode.verified) {
            throw ExpectedException("인증 코드 검증이 필요합니다.", HttpStatus.BAD_REQUEST)
        }

        if (passwordResetCode.code != reqDto.code) {
            throw ExpectedException("인증 코드가 일치하지 않습니다.", HttpStatus.BAD_REQUEST)
        }

        val account =
            accountJpaRepository
                .findByEmail(reqDto.email)
                .orElseThrow { ExpectedException("존재하지 않는 이메일입니다.", HttpStatus.NOT_FOUND) }

        // 메일함만 탈취해 패스키를 우회하지 못하게 한다.
        val requiresPasskey = mfaEnvironment.enabled && passkeyJpaRepository.existsByAccountId(requireNotNull(account.id))
        if (requiresPasskey && reqDto.challengeId == null) {
            // 안내만 하는 응답이라 한도를 되돌린다. 새 비밀번호를 비교하기 전이라 현재 비밀번호를 맞혀 보는 데 쓸 수 없다.
            passwordResetRateLimitService.refund(reqDto.email, PasswordResetRateLimitType.MODIFY_PASSWORD)
            throw ExpectedException("패스키 인증이 필요합니다.", HttpStatus.PRECONDITION_REQUIRED)
        }

        if (passwordEncoder.matches(reqDto.newPassword, account.password)) {
            throw ExpectedException("이전 비밀번호와 동일한 비밀번호는 사용할 수 없습니다.", HttpStatus.BAD_REQUEST)
        }

        if (requiresPasskey) {
            mfaAuthenticator.verify(
                account = account,
                purpose = MfaChallengePurpose.PASSWORD_RESET,
                boundTokenHash = OpaqueTokenHashUtil.hash(reqDto.code),
                challengeId = requireNotNull(reqDto.challengeId),
                code = null,
                credential = reqDto.credential,
            )
        }

        account.password = passwordEncoder.encode(reqDto.newPassword)!!
        accountJpaRepository.save(account)

        passwordResetCodeRedisRepository.deleteById(passwordResetCode.email)

        // 저장된 값은 계정 이메일이라, 대소문자가 다르게 입력된 이메일로 찾으면 하나도 지워지지 않는다.
        val tokens = oauthRefreshTokenRedisRepository.findAllByEmail(account.email)
        oauthRefreshTokenRedisRepository.deleteAll(tokens)

        // 비밀번호를 바꾸는 이유는 계정 탈취 대응인 경우가 많다.
        // IdP 세션이 살아 있으면 공격자가 기존 쿠키로 계속 새 인가를 받을 수 있으므로
        // refresh token과 함께 세션도 전부 끊는다.
        val sessions = idpSessionRedisRepository.findAllByEmail(account.email)
        idpSessionRedisRepository.deleteAll(sessions)
        trustedDeviceRedisRepository.deleteAll(trustedDeviceRedisRepository.findAllByEmail(account.email))
        mfaLoginRedisRepository.deleteAll(mfaLoginRedisRepository.findAllByEmail(account.email))
    }
}
