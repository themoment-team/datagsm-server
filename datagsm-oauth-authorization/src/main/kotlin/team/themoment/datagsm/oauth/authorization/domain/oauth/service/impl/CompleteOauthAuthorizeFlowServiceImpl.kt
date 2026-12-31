package team.themoment.datagsm.oauth.authorization.domain.oauth.service.impl

import org.springframework.data.repository.findByIdOrNull
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.util.UriComponentsBuilder
import team.themoment.datagsm.common.domain.account.entity.AccountJpaEntity
import team.themoment.datagsm.common.domain.account.entity.constant.AccountStatus
import team.themoment.datagsm.common.domain.account.repository.AccountJpaRepository
import team.themoment.datagsm.common.domain.mfa.entity.MfaLoginRedisEntity
import team.themoment.datagsm.common.domain.mfa.repository.MfaLoginRedisRepository
import team.themoment.datagsm.common.domain.mfa.repository.TrustedDeviceRedisRepository
import team.themoment.datagsm.common.domain.oauth.dto.internal.StudentDataEditInput
import team.themoment.datagsm.common.domain.oauth.dto.request.OauthAuthorizeSubmitReqDto
import team.themoment.datagsm.common.domain.oauth.entity.OauthAuthorizeStateRedisEntity
import team.themoment.datagsm.common.domain.oauth.exception.OAuthException
import team.themoment.datagsm.common.domain.oauth.repository.OauthAuthorizeStateRedisRepository
import team.themoment.datagsm.common.global.data.OauthEnvironment
import team.themoment.datagsm.oauth.authorization.domain.oauth.component.OauthLoginCompleter
import team.themoment.datagsm.oauth.authorization.domain.oauth.component.StudentDataEditResolver
import team.themoment.datagsm.oauth.authorization.domain.oauth.service.CompleteOauthAuthorizeFlowService
import team.themoment.datagsm.oauth.authorization.global.data.MfaEnvironment
import team.themoment.datagsm.oauth.authorization.global.security.annotation.PasswordResetRateLimitType
import team.themoment.datagsm.oauth.authorization.global.security.service.OAuthClientRateLimitService
import team.themoment.datagsm.oauth.authorization.global.security.service.PasswordResetRateLimitService
import team.themoment.sdk.exception.ExpectedException
import java.net.URI
import java.util.UUID

@Service
class CompleteOauthAuthorizeFlowServiceImpl(
    private val accountJpaRepository: AccountJpaRepository,
    private val oauthAuthorizeStateRedisRepository: OauthAuthorizeStateRedisRepository,
    private val trustedDeviceRedisRepository: TrustedDeviceRedisRepository,
    private val mfaLoginRedisRepository: MfaLoginRedisRepository,
    private val studentDataEditResolver: StudentDataEditResolver,
    private val oauthLoginCompleter: OauthLoginCompleter,
    private val passwordEncoder: PasswordEncoder,
    private val oauthEnvironment: OauthEnvironment,
    private val mfaEnvironment: MfaEnvironment,
    private val oauthClientRateLimitService: OAuthClientRateLimitService,
    private val passwordResetRateLimitService: PasswordResetRateLimitService,
) : CompleteOauthAuthorizeFlowService {
    companion object {
        private const val MFA_PATH = "/oauth/mfa"
    }

    @Transactional
    override fun execute(reqDto: OauthAuthorizeSubmitReqDto): ResponseEntity<Void> {
        val stateEntity =
            oauthAuthorizeStateRedisRepository
                .findById(reqDto.token)
                .orElseThrow {
                    OAuthException.InvalidRequest("인증 토큰이 유효하지 않거나 만료되었습니다. 다시 시도해주세요.")
                }

        val rateLimitResult = oauthClientRateLimitService.tryConsumeAndReturnRemaining(stateEntity.clientId)
        if (!rateLimitResult.consumed) {
            throw ExpectedException("요청 한도를 초과했습니다.", HttpStatus.TOO_MANY_REQUESTS)
        }

        if (!reqDto.email.endsWith("@gsm.hs.kr", ignoreCase = true)) {
            throw ExpectedException("이메일 또는 비밀번호가 일치하지 않습니다.", HttpStatus.UNAUTHORIZED)
        }

        // 클라이언트별 한도는 그 클라이언트의 모든 사용자가 나눠 쓰므로 한 계정에 대한 비밀번호 대입을 막지 못한다.
        // 유효한 state를 거친 요청만 차감해, 아무 토큰으로나 남의 계정 한도를 깎는 잠금 공격을 막는다.
        consumeLoginAttempt(reqDto.email)

        val account =
            accountJpaRepository
                .findByEmail(reqDto.email)
                .orElseThrow { ExpectedException("이메일 또는 비밀번호가 일치하지 않습니다.", HttpStatus.UNAUTHORIZED) }

        if (!passwordEncoder.matches(reqDto.password, account.password)) {
            throw ExpectedException("이메일 또는 비밀번호가 일치하지 않습니다.", HttpStatus.UNAUTHORIZED)
        }
        // 비밀번호가 맞은 시도는 되돌려, 정상 사용자의 로그인·재시도가 한도를 소모하지 않게 한다.
        passwordResetRateLimitService.refund(reqDto.email, PasswordResetRateLimitType.LOGIN)

        if (account.status != AccountStatus.ACTIVE) {
            throw ExpectedException("아직 승인되지 않은 계정입니다.", HttpStatus.FORBIDDEN)
        }

        val studentData = StudentDataEditInput.from(reqDto)
        val location =
            if (requiresMfa(account, stateEntity)) {
                startMfaLogin(account, stateEntity, studentData)
            } else {
                oauthLoginCompleter.complete(account, stateEntity, studentData)
            }

        return ResponseEntity
            .status(HttpStatus.FOUND)
            .location(URI.create(location))
            .build()
    }

    private fun requiresMfa(
        account: AccountJpaEntity,
        stateEntity: OauthAuthorizeStateRedisEntity,
    ): Boolean {
        if (!mfaEnvironment.enabled) return false

        val trustedDevice = stateEntity.trustedDeviceHash?.let { trustedDeviceRedisRepository.findByIdOrNull(it) }
        return trustedDevice?.email != account.email
    }

    private fun startMfaLogin(
        account: AccountJpaEntity,
        stateEntity: OauthAuthorizeStateRedisEntity,
        studentData: StudentDataEditInput,
    ): String {
        studentDataEditResolver.validate(account, studentData)

        val ttl = oauthEnvironment.authorizeStateExpirationMs / 1000
        val token = UUID.randomUUID().toString()
        mfaLoginRedisRepository.save(
            MfaLoginRedisEntity(
                token = token,
                email = account.email,
                stateToken = stateEntity.token,
                studentData = studentData,
                ttl = ttl,
            ),
        )
        // 로그인 화면에 오래 머문 사용자가 추가 인증 도중에 만료되지 않게 한다.
        // 신뢰 표시는 지운다. 남겨 두면 자기 계정으로 연장을 반복해, 남의 신뢰 기기에서 만든 state를 계속 살려 둘 수 있다.
        oauthAuthorizeStateRedisRepository.save(stateEntity.copy(trustedDeviceHash = null, ttl = ttl))

        return UriComponentsBuilder
            .fromUriString(oauthEnvironment.frontendUrl)
            .path(MFA_PATH)
            .queryParam("token", token)
            .build()
            .toUriString()
    }

    private fun consumeLoginAttempt(email: String) {
        val result = passwordResetRateLimitService.tryConsume(email, PasswordResetRateLimitType.LOGIN)
        if (!result.consumed) {
            throw ExpectedException("로그인 시도 횟수를 초과했습니다. 잠시 후 다시 시도해주세요.", HttpStatus.TOO_MANY_REQUESTS)
        }
    }
}
