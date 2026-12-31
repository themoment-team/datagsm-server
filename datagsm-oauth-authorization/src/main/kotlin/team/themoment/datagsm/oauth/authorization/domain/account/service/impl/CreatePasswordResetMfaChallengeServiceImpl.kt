package team.themoment.datagsm.oauth.authorization.domain.account.service.impl

import org.springframework.data.redis.core.RedisTemplate
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import team.themoment.datagsm.common.domain.account.dto.request.VerifyPasswordResetCodeReqDto
import team.themoment.datagsm.common.domain.account.entity.PasswordResetCodeRedisEntity
import team.themoment.datagsm.common.domain.account.repository.AccountJpaRepository
import team.themoment.datagsm.common.domain.account.repository.PasswordResetCodeRedisRepository
import team.themoment.datagsm.common.domain.mfa.dto.response.MfaChallengeResDto
import team.themoment.datagsm.common.domain.mfa.entity.constant.MfaChallengePurpose
import team.themoment.datagsm.common.global.security.util.OpaqueTokenHashUtil
import team.themoment.datagsm.oauth.authorization.domain.account.service.CreatePasswordResetMfaChallengeService
import team.themoment.datagsm.oauth.authorization.domain.mfa.component.MfaAuthenticator
import team.themoment.datagsm.oauth.authorization.global.security.annotation.PasswordResetRateLimitType
import team.themoment.datagsm.oauth.authorization.global.security.annotation.PasswordResetRateLimited
import team.themoment.datagsm.oauth.authorization.global.util.EmailCodeValidator
import team.themoment.sdk.exception.ExpectedException
import java.time.Duration

@Service
class CreatePasswordResetMfaChallengeServiceImpl(
    private val passwordResetCodeRedisRepository: PasswordResetCodeRedisRepository,
    private val accountJpaRepository: AccountJpaRepository,
    private val mfaAuthenticator: MfaAuthenticator,
    private val redisTemplate: RedisTemplate<String, String>,
) : CreatePasswordResetMfaChallengeService {
    // 재설정 코드를 맞혀 볼 수 있는 또 하나의 입구라, 코드 검증과 같은 버킷에서 함께 센다.
    @PasswordResetRateLimited(type = PasswordResetRateLimitType.CHECK_CODE)
    @Transactional(readOnly = true)
    override fun execute(reqDto: VerifyPasswordResetCodeReqDto): MfaChallengeResDto {
        val passwordResetCode =
            EmailCodeValidator.validatePasswordResetCode(reqDto.email, reqDto.code, passwordResetCodeRedisRepository)
        if (!passwordResetCode.verified) {
            throw ExpectedException("인증 코드 검증이 필요합니다.", HttpStatus.BAD_REQUEST)
        }
        val account =
            accountJpaRepository
                .findByEmail(reqDto.email)
                .orElseThrow { ExpectedException("존재하지 않는 이메일입니다.", HttpStatus.NOT_FOUND) }

        // 이메일은 재설정 코드로 이미 확인했으므로, 패스키가 없다고 이메일 코드를 또 보내지 않는다.
        val challenge =
            mfaAuthenticator.requestPasskey(account, MfaChallengePurpose.PASSWORD_RESET, OpaqueTokenHashUtil.hash(reqDto.code))
                ?: throw ExpectedException("등록된 패스키가 없습니다.", HttpStatus.CONFLICT)

        // 패스키로 인증하는 사이에 재설정 코드가 먼저 만료되지 않게 한다.
        // 통째로 다시 저장하면 그 사이에 사용된 코드가 되살아나거나 새로 받은 코드를 덮어쓴다.
        redisTemplate.expire("${PasswordResetCodeRedisEntity.KEYSPACE}:${passwordResetCode.email}", CODE_TTL)
        return challenge
    }

    companion object {
        private val CODE_TTL = Duration.ofMinutes(5)
    }
}
