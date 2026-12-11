package team.themoment.datagsm.oauth.authorization.domain.oauth.service.impl

import org.springframework.data.repository.findByIdOrNull
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.stereotype.Service
import team.themoment.datagsm.common.domain.oauth.repository.IdpSessionRedisRepository
import team.themoment.datagsm.common.domain.oauth.repository.OauthRefreshTokenRedisRepository
import team.themoment.datagsm.common.global.data.OauthEnvironment
import team.themoment.datagsm.common.global.security.util.IdpSessionCookieFactory
import team.themoment.datagsm.oauth.authorization.domain.oauth.service.LogoutIdpSessionService

@Service
class LogoutIdpSessionServiceImpl(
    private val idpSessionRedisRepository: IdpSessionRedisRepository,
    private val oauthRefreshTokenRedisRepository: OauthRefreshTokenRedisRepository,
    private val oauthEnvironment: OauthEnvironment,
) : LogoutIdpSessionService {
    // 세션이 이미 없더라도 204로 응답한다. 존재 여부를 알려주면 쿠키 값만 가진 쪽에
    // 유효한 세션인지 판별할 단서를 주게 되고, 사용자 입장에서도 결과는 동일하다.
    override fun execute(sessionId: String?): ResponseEntity<Void> {
        sessionId
            ?.takeIf { it.isNotBlank() }
            ?.let { idpSessionRedisRepository.findByIdOrNull(it) }
            ?.let { revokeAllLogins(it.email) }

        return ResponseEntity
            .status(HttpStatus.NO_CONTENT)
            .header(
                HttpHeaders.SET_COOKIE,
                IdpSessionCookieFactory.expired(oauthEnvironment).toString(),
            ).build()
    }

    // 다른 기기의 IdP 세션이 남아 있으면 refresh token을 지워도 비밀번호 없이 다시 로그인되므로 함께 끊는다.
    // 세션이 있어야 계정을 찾을 수 있으므로, 도중에 실패해도 다시 시도할 수 있게 세션을 마지막에 지운다.
    private fun revokeAllLogins(email: String) {
        oauthRefreshTokenRedisRepository.deleteAll(oauthRefreshTokenRedisRepository.findAllByEmail(email))
        idpSessionRedisRepository.deleteAll(idpSessionRedisRepository.findAllByEmail(email))
    }
}
