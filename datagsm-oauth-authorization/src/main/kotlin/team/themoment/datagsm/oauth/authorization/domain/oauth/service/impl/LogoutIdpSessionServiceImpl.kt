package team.themoment.datagsm.oauth.authorization.domain.oauth.service.impl

import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.stereotype.Service
import team.themoment.datagsm.common.domain.oauth.dto.request.OauthLogoutReqDto
import team.themoment.datagsm.common.domain.oauth.entity.OauthRefreshTokenRedisEntity
import team.themoment.datagsm.common.domain.oauth.repository.IdpSessionRedisRepository
import team.themoment.datagsm.common.domain.oauth.repository.OauthRefreshTokenRedisRepository
import team.themoment.datagsm.common.global.data.OauthEnvironment
import team.themoment.datagsm.common.global.security.util.IdpSessionCookieFactory
import team.themoment.datagsm.oauth.authorization.domain.oauth.service.LogoutIdpSessionService
import team.themoment.datagsm.oauth.authorization.global.security.jwt.JwtProvider

@Service
class LogoutIdpSessionServiceImpl(
    private val idpSessionRedisRepository: IdpSessionRedisRepository,
    private val oauthRefreshTokenRedisRepository: OauthRefreshTokenRedisRepository,
    private val jwtProvider: JwtProvider,
    private val oauthEnvironment: OauthEnvironment,
) : LogoutIdpSessionService {
    // 세션이나 토큰이 이미 없더라도 204로 응답한다. 존재 여부를 알려주면 쿠키 값이나 토큰만 가진 쪽에
    // 유효한지 판별할 단서를 주게 되고, 사용자 입장에서도 결과는 동일하다.
    override fun execute(
        sessionId: String?,
        reqDto: OauthLogoutReqDto?,
    ): ResponseEntity<Void> {
        if (!sessionId.isNullOrBlank()) {
            idpSessionRedisRepository.deleteById(sessionId)
        }
        reqDto
            ?.refreshToken
            ?.takeIf { it.isNotBlank() }
            ?.let { revokeLogin(it) }

        return ResponseEntity
            .status(HttpStatus.NO_CONTENT)
            .header(
                HttpHeaders.SET_COOKIE,
                IdpSessionCookieFactory.expired(oauthEnvironment).toString(),
            ).build()
    }

    // 이미 회전된 토큰이어도 그 로그인을 폐기한다. 갱신에 쓰였다면 재사용 탐지로 같은 family가 폐기되므로 결과가 같고,
    // 갱신과 로그아웃이 겹쳐 앱이 직전 토큰을 보내도 로그아웃이 빠지지 않는다.
    private fun revokeLogin(refreshToken: String) {
        if (!jwtProvider.validateToken(refreshToken)) return
        val familyId = jwtProvider.getFamilyIdFromToken(refreshToken) ?: return
        oauthRefreshTokenRedisRepository.deleteById(
            OauthRefreshTokenRedisEntity.idOf(
                jwtProvider.getEmailFromToken(refreshToken),
                jwtProvider.getClientIdFromToken(refreshToken),
                familyId,
            ),
        )
    }
}
