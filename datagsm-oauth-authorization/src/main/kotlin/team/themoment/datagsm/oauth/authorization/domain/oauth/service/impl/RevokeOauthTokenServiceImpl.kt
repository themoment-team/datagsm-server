package team.themoment.datagsm.oauth.authorization.domain.oauth.service.impl

import org.springframework.data.repository.findByIdOrNull
import org.springframework.http.HttpStatus
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import team.themoment.datagsm.common.domain.client.entity.ClientJpaEntity
import team.themoment.datagsm.common.domain.client.repository.ClientJpaRepository
import team.themoment.datagsm.common.domain.oauth.dto.request.Oauth2RevokeReqDto
import team.themoment.datagsm.common.domain.oauth.entity.OauthRefreshTokenRedisEntity
import team.themoment.datagsm.common.domain.oauth.exception.OAuthException
import team.themoment.datagsm.common.domain.oauth.repository.OauthRefreshTokenRedisRepository
import team.themoment.datagsm.oauth.authorization.domain.oauth.service.RevokeOauthTokenService
import team.themoment.datagsm.oauth.authorization.global.security.jwt.JwtProvider
import team.themoment.datagsm.oauth.authorization.global.security.service.OAuthClientRateLimitService
import team.themoment.sdk.exception.ExpectedException

@Service
class RevokeOauthTokenServiceImpl(
    private val clientJpaRepository: ClientJpaRepository,
    private val passwordEncoder: PasswordEncoder,
    private val jwtProvider: JwtProvider,
    private val oauthRefreshTokenRedisRepository: OauthRefreshTokenRedisRepository,
    private val oauthClientRateLimitService: OAuthClientRateLimitService,
) : RevokeOauthTokenService {
    @Transactional(readOnly = true)
    override fun execute(reqDto: Oauth2RevokeReqDto) {
        val token =
            reqDto.token?.takeIf { it.isNotBlank() }
                ?: throw OAuthException.InvalidRequest("token 파라미터가 필요합니다.")
        val clientId =
            reqDto.clientId?.takeIf { it.isNotBlank() }
                ?: throw OAuthException.InvalidRequest("client_id 파라미터가 필요합니다.")

        if (!oauthClientRateLimitService.tryConsumeAndReturnRemaining(clientId).consumed) {
            throw ExpectedException("요청 한도를 초과했습니다.", HttpStatus.TOO_MANY_REQUESTS)
        }
        val client = authenticateClient(clientId, reqDto.clientSecret)

        // RFC 7009 2.2: 유효하지 않거나 이미 만료된 토큰도 폐기된 것과 같으므로 성공으로 응답한다.
        if (!jwtProvider.validateToken(token)) return

        val familyId = jwtProvider.getFamilyIdFromToken(token)
        if (familyId == null) {
            // access token은 서명만으로 검증되는 JWT라 서버에서 폐기할 수 없다. 폐기된 것처럼 응답하면 앱이 안전하다고 오해한다.
            if (jwtProvider.isAccessToken(token)) {
                throw OAuthException.UnsupportedTokenType("refresh token만 폐기할 수 있습니다.")
            }
            // familyId 도입 전에 발급된 refresh token은 갱신이 거부되어 이미 쓸 수 없으므로 유효하지 않은 토큰과 같이 성공으로 응답한다.
            return
        }

        if (jwtProvider.getClientIdFromToken(token) != client.id) {
            throw OAuthException.InvalidClient("토큰이 해당 클라이언트에게 발급되지 않았습니다.")
        }

        // 이미 회전된 토큰이어도 그 로그인을 폐기한다. 갱신에 쓰였다면 재사용 탐지로 같은 family가 폐기되므로 결과가 같고,
        // 갱신과 폐기가 겹쳐 앱이 직전 토큰을 보내도 폐기가 빠지지 않는다.
        oauthRefreshTokenRedisRepository.deleteById(
            OauthRefreshTokenRedisEntity.idOf(jwtProvider.getEmailFromToken(token), client.id, familyId),
        )
    }

    // refresh token 갱신과 같은 규칙이다. secret을 보내면 확인하고, 생략하면 클라이언트가 존재하는지만 본다.
    private fun authenticateClient(
        clientId: String,
        clientSecret: String?,
    ): ClientJpaEntity {
        val client =
            clientJpaRepository.findByIdOrNull(clientId)
                ?: throw OAuthException.InvalidClient("존재하지 않는 클라이언트입니다.")
        if (!clientSecret.isNullOrBlank() && !passwordEncoder.matches(clientSecret, client.secret)) {
            throw OAuthException.InvalidClient("클라이언트 인증에 실패했습니다.")
        }
        return client
    }
}
