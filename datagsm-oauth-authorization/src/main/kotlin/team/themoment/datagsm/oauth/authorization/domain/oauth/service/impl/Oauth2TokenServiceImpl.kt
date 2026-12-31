package team.themoment.datagsm.oauth.authorization.domain.oauth.service.impl

import org.springframework.data.repository.findByIdOrNull
import org.springframework.http.HttpStatus
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import team.themoment.datagsm.common.domain.account.repository.AccountJpaRepository
import team.themoment.datagsm.common.domain.application.repository.OAuthScopeJpaRepository
import team.themoment.datagsm.common.domain.client.entity.ClientJpaEntity
import team.themoment.datagsm.common.domain.client.entity.constant.OAuthScope
import team.themoment.datagsm.common.domain.client.repository.ClientJpaRepository
import team.themoment.datagsm.common.domain.oauth.dto.request.Oauth2TokenReqDto
import team.themoment.datagsm.common.domain.oauth.dto.response.Oauth2TokenResDto
import team.themoment.datagsm.common.domain.oauth.entity.OauthCodeRedisEntity
import team.themoment.datagsm.common.domain.oauth.entity.OauthRefreshTokenRedisEntity
import team.themoment.datagsm.common.domain.oauth.entity.constant.GrantType
import team.themoment.datagsm.common.domain.oauth.entity.constant.PkceChallengeMethod
import team.themoment.datagsm.common.domain.oauth.exception.OAuthException
import team.themoment.datagsm.common.domain.oauth.repository.OauthCodeRedisRepository
import team.themoment.datagsm.common.domain.oauth.repository.OauthRefreshTokenRedisRepository
import team.themoment.datagsm.common.global.data.OauthEnvironment
import team.themoment.datagsm.oauth.authorization.domain.oauth.component.PendingStudentDataEditChecker
import team.themoment.datagsm.oauth.authorization.domain.oauth.service.Oauth2TokenService
import team.themoment.datagsm.oauth.authorization.global.data.OauthJwtProvisionEnvironment
import team.themoment.datagsm.oauth.authorization.global.security.jwt.JwtProvider
import team.themoment.datagsm.oauth.authorization.global.security.service.OAuthClientRateLimitService
import team.themoment.datagsm.oauth.authorization.global.util.PkceVerifier
import team.themoment.sdk.exception.ExpectedException
import team.themoment.sdk.logging.logger.logger
import java.security.MessageDigest
import java.time.Duration
import java.util.UUID

@Service
class Oauth2TokenServiceImpl(
    private val oauthCodeRedisRepository: OauthCodeRedisRepository,
    private val oauthRefreshTokenRedisRepository: OauthRefreshTokenRedisRepository,
    private val clientJpaRepository: ClientJpaRepository,
    private val accountJpaRepository: AccountJpaRepository,
    private val passwordEncoder: PasswordEncoder,
    private val jwtProvider: JwtProvider,
    private val jwtEnvironment: OauthJwtProvisionEnvironment,
    private val oauthScopeJpaRepository: OAuthScopeJpaRepository,
    private val oauthClientRateLimitService: OAuthClientRateLimitService,
    private val oauthEnvironment: OauthEnvironment,
    private val pendingStudentDataEditChecker: PendingStudentDataEditChecker,
) : Oauth2TokenService {
    @Transactional
    override fun execute(reqDto: Oauth2TokenReqDto): Oauth2TokenResDto {
        val grantType = GrantType.from(reqDto.grantType)

        reqDto.clientId?.let { clientId ->
            val result = oauthClientRateLimitService.tryConsumeAndReturnRemaining(clientId)
            if (!result.consumed) {
                throw ExpectedException("요청 한도를 초과했습니다.", HttpStatus.TOO_MANY_REQUESTS)
            }
        }

        return when (grantType) {
            GrantType.AUTHORIZATION_CODE -> handleAuthorizationCode(reqDto)
            GrantType.REFRESH_TOKEN -> handleRefreshToken(reqDto)
            GrantType.CLIENT_CREDENTIALS -> handleClientCredentials(reqDto)
        }
    }

    private fun handleAuthorizationCode(reqDto: Oauth2TokenReqDto): Oauth2TokenResDto {
        if (reqDto.code.isNullOrBlank()) {
            throw OAuthException.InvalidRequest("code 파라미터가 필요합니다.")
        }
        if (reqDto.clientId.isNullOrBlank()) {
            throw OAuthException.InvalidRequest("client_id 파라미터가 필요합니다.")
        }

        val oauthCode =
            oauthCodeRedisRepository.findByIdOrNull(reqDto.code!!)
                ?: throw OAuthException.InvalidGrant("Authorization Code가 유효하지 않거나 만료되었습니다.")

        val hasPkce = oauthCode.codeChallenge != null
        val client =
            if (hasPkce && reqDto.clientSecret.isNullOrBlank()) {
                validateClientWithoutSecret(reqDto.clientId!!)
            } else {
                if (reqDto.clientSecret.isNullOrBlank()) {
                    throw OAuthException.InvalidRequest("client_secret 파라미터가 필요합니다.")
                }
                validateClient(reqDto.clientId!!, reqDto.clientSecret!!)
            }

        if (oauthCode.clientId != reqDto.clientId) {
            throw OAuthException.InvalidGrant("코드가 해당 클라이언트에게 발급되지 않았습니다.")
        }

        if (oauthCode.redirectUri != null) {
            if (reqDto.redirectUri == null) {
                throw OAuthException.InvalidRequest("redirect_uri가 필요합니다.")
            }
            if (oauthCode.redirectUri != reqDto.redirectUri) {
                throw OAuthException.InvalidGrant("redirect_uri가 일치하지 않습니다.")
            }
        }

        if (reqDto.redirectUri != null && !client.redirectUrls.contains(reqDto.redirectUri)) {
            throw OAuthException.InvalidRequest("등록되지 않은 redirect_uri입니다.")
        }

        val codeChallenge = oauthCode.codeChallenge
        if (codeChallenge != null) {
            val codeVerifier =
                reqDto.codeVerifier
                    ?: throw OAuthException.InvalidRequest("code_verifier가 필요합니다.")

            val challengeMethod =
                PkceChallengeMethod.fromOrNull(oauthCode.codeChallengeMethod)
                    ?: throw OAuthException.InvalidGrant("지원하지 않는 code_challenge_method입니다.")

            if (!PkceVerifier.verify(codeChallenge, challengeMethod, codeVerifier)) {
                throw OAuthException.InvalidGrant("PKCE 검증에 실패했습니다.")
            }
        }

        val account =
            accountJpaRepository
                .findByEmail(oauthCode.email)
                .orElseThrow { ExpectedException("사용자를 찾을 수 없습니다.", HttpStatus.NOT_FOUND) }

        // 인가 코드는 authorize 시작 시점의 scope를 담고 있으므로, 그 사이 client에서 제거된 scope는 여기서 걸러낸다.
        val allowedScopes = client.retainCurrentScopes(oauthCode.scopes)
        if (lostAllPermissionScopes(oauthCode.scopes, allowedScopes)) {
            oauthCodeRedisRepository.delete(oauthCode)
            throw OAuthException.InvalidGrant("클라이언트의 권한 범위가 변경되었습니다. 다시 로그인해주세요.")
        }

        val scopesToGrant = reqDto.scope ?: allowedScopes
        if (!allowedScopes.containsAll(scopesToGrant)) {
            throw OAuthException.InvalidScope("요청한 scope가 인가 코드의 scope를 초과합니다.")
        }
        val grantedScopes = stringsToScopes(scopesToGrant)

        claimAuthorizationCode(oauthCode)

        // 선점 이후의 실패는 서버 쪽 사정이고 토큰은 아직 응답으로 나가지 않았다.
        // 선점을 풀어 두어야 클라이언트가 같은 코드로 다시 시도할 수 있다.
        try {
            val accessToken = jwtProvider.generateOauthAccessToken(account.email, account.role, client.id, grantedScopes)
            val familyId = UUID.randomUUID().toString()
            val refreshToken = jwtProvider.generateOauthRefreshToken(account.email, client.id, familyId)

            val idToken =
                if (OAuthScope.OPENID in scopesToGrant) {
                    jwtProvider.generateIdToken(account.email, client.id, oauthCode.nonce)
                } else {
                    null
                }

            evictOldestFamilies(account.email, client.id)
            saveRefreshToken(account.email, client.id, familyId, refreshToken, scopesToGrant)
            oauthCodeRedisRepository.delete(oauthCode)

            return Oauth2TokenResDto(
                accessToken = accessToken,
                tokenType = "Bearer",
                expiresIn = jwtEnvironment.accessTokenExpiration / 1000,
                refreshToken = refreshToken,
                scope = formatScopes(grantedScopes, scopesToGrant),
                idToken = idToken,
            )
        } catch (e: RuntimeException) {
            oauthCodeRedisRepository.releaseUsage(oauthCode.code)
            throw e
        }
    }

    // 조회 후 마지막에 삭제하는 방식은 그 사이에 들어온 같은 코드의 요청도 통과시킨다.
    // 사용권을 원자적으로 하나만 선점하게 해서 코드 하나로 토큰이 두 번 발급되지 않게 한다.
    // 검증을 모두 통과한 뒤에 선점하므로, 파라미터 실수로 실패한 정상 클라이언트는 같은 코드로 다시 시도할 수 있다.
    // 재사용이 감지되면 코드 자체도 지워, 사용 표시 키 하나에만 방어를 맡기지 않는다.
    private fun claimAuthorizationCode(oauthCode: OauthCodeRedisEntity) {
        val claimed =
            oauthCodeRedisRepository.claimUsage(
                oauthCode.code,
                oauthCode.clientId,
                Duration.ofSeconds(oauthEnvironment.codeExpirationSeconds),
            )
        if (!claimed) {
            logger().warn("Rejected reused authorization code for clientId {}", oauthCode.clientId)
            oauthCodeRedisRepository.delete(oauthCode)
            throw OAuthException.InvalidGrant("이미 사용된 인가 코드입니다.")
        }
    }

    private fun handleRefreshToken(reqDto: Oauth2TokenReqDto): Oauth2TokenResDto {
        if (reqDto.refreshToken.isNullOrBlank()) {
            throw OAuthException.InvalidRequest("refresh_token 파라미터가 필요합니다.")
        }
        if (reqDto.clientId.isNullOrBlank()) {
            throw OAuthException.InvalidRequest("client_id 파라미터가 필요합니다.")
        }

        val refreshToken = reqDto.refreshToken!!
        if (!jwtProvider.validateToken(refreshToken)) {
            throw OAuthException.InvalidGrant("Refresh Token이 유효하지 않거나 만료되었습니다.")
        }

        val email = jwtProvider.getEmailFromToken(refreshToken)
        val clientIdFromToken = jwtProvider.getClientIdFromToken(refreshToken)
        val familyId =
            jwtProvider.getFamilyIdFromToken(refreshToken)
                ?: throw OAuthException.InvalidGrant("Refresh Token이 유효하지 않거나 만료되었습니다.")

        val client =
            if (reqDto.clientSecret.isNullOrBlank()) {
                validateClientWithoutSecret(reqDto.clientId!!)
            } else {
                validateClient(reqDto.clientId!!, reqDto.clientSecret!!)
            }

        if (clientIdFromToken != reqDto.clientId) {
            throw OAuthException.InvalidGrant("토큰이 해당 클라이언트에게 발급되지 않았습니다.")
        }

        val storedToken =
            oauthRefreshTokenRedisRepository.findByIdOrNull(
                OauthRefreshTokenRedisEntity.idOf(email, clientIdFromToken, familyId),
            ) ?: throw OAuthException.InvalidGrant("Refresh Token이 유효하지 않거나 만료되었습니다.")

        // 이미 회전된 토큰의 재사용이므로 같은 로그인에서 이어진 family만 폐기하고, 다른 기기·앱의 로그인은 유지한다.
        if (!MessageDigest.isEqual(
                storedToken.token.toByteArray(),
                refreshToken.toByteArray(),
            )
        ) {
            logger().warn("Rejected reused refresh token for clientId {} and familyId {}", clientIdFromToken, familyId)
            oauthRefreshTokenRedisRepository.deleteById(storedToken.id)
            throw OAuthException.InvalidGrant("Refresh Token이 유효하지 않거나 만료되었습니다.")
        }

        val account =
            accountJpaRepository
                .findByEmail(email)
                .orElseThrow { ExpectedException("사용자를 찾을 수 없습니다.", HttpStatus.NOT_FOUND) }

        // 갱신은 로그인을 다시 거치지 않으므로, 여기서 막지 않으면 정보 수정 강제가 로그인 상태 유지로 우회된다.
        // 토큰을 폐기해 SP가 /authorize로 돌아오게 하고, 그곳에서 정보 수정 절차를 밟게 한다.
        if (pendingStudentDataEditChecker.hasPendingRequest(account)) {
            revokeAllFamilies(email, clientIdFromToken)
            throw OAuthException.InvalidGrant("정보 수정이 필요합니다. 다시 로그인해주세요.")
        }

        // 사용자가 동의한 scope(저장된 scope) 중 client에 아직 남아 있는 것만 부여한다.
        // client에 새로 추가된 scope는 동의를 받지 않았으므로 넓히지 않고, 제거된 scope는 더 이상 이어지지 않게 한다.
        // scope 파라미터로 줄인 범위는 이번 access token에만 적용하고, refresh token에는 원래 동의 범위를 유지한다(RFC 6749 6절).
        val allowedScopes = client.retainCurrentScopes(storedToken.scopes)
        if (lostAllPermissionScopes(storedToken.scopes, allowedScopes)) {
            revokeAllFamilies(email, clientIdFromToken)
            throw OAuthException.InvalidGrant("클라이언트의 권한 범위가 변경되었습니다. 다시 로그인해주세요.")
        }

        val scopesToGrant = reqDto.scope ?: allowedScopes
        if (!allowedScopes.containsAll(scopesToGrant)) {
            throw OAuthException.InvalidScope("재발급 요청한 권한 범위가 기존 권한 범위를 초과합니다.")
        }
        val grantedScopes = stringsToScopes(scopesToGrant)

        val newAccessToken = jwtProvider.generateOauthAccessToken(email, account.role, clientIdFromToken, grantedScopes)
        val newRefreshToken = jwtProvider.generateOauthRefreshToken(email, clientIdFromToken, familyId)

        saveRefreshToken(email, clientIdFromToken, familyId, newRefreshToken, allowedScopes)

        return Oauth2TokenResDto(
            accessToken = newAccessToken,
            tokenType = "Bearer",
            expiresIn = jwtEnvironment.accessTokenExpiration / 1000,
            refreshToken = newRefreshToken,
            scope = formatScopes(grantedScopes, scopesToGrant),
        )
    }

    private fun handleClientCredentials(reqDto: Oauth2TokenReqDto): Oauth2TokenResDto {
        validateClientCredentials(reqDto)

        val client = validateClient(reqDto.clientId!!, reqDto.clientSecret!!)

        val requestedScopes = reqDto.scope ?: emptySet()
        val grantedScopes = calculateGrantedScopes(client.scopes, requestedScopes)

        val accessToken = jwtProvider.generateClientCredentialsAccessToken(client.id, grantedScopes)

        return Oauth2TokenResDto(
            accessToken = accessToken,
            tokenType = "Bearer",
            expiresIn = jwtEnvironment.accessTokenExpiration / 1000,
            refreshToken = null,
            scope = grantedScopes.joinToString(" ") { it.scope },
        )
    }

    private fun validateClient(
        clientId: String,
        clientSecret: String,
    ): ClientJpaEntity {
        val client =
            clientJpaRepository.findByIdOrNull(clientId)
                ?: throw OAuthException.InvalidClient("존재하지 않는 클라이언트입니다.")

        if (!passwordEncoder.matches(clientSecret, client.secret)) {
            throw OAuthException.InvalidClient("클라이언트 인증에 실패했습니다.")
        }

        return client
    }

    private fun validateClientWithoutSecret(clientId: String): ClientJpaEntity =
        clientJpaRepository.findByIdOrNull(clientId)
            ?: throw OAuthException.InvalidClient("존재하지 않는 클라이언트입니다.")

    // scope 생략 시 client의 허용 scope를 모두 부여한다. authorization_code와 달리 opt-in scope도 제외하지 않는다.
    // 사용자 동의 절차가 없고, client가 허용 scope를 모두 명시해 요청해도 결과가 같다. 생략을 막으면 기존 client가 깨질 수 있어 의도적으로 유지한다.
    private fun calculateGrantedScopes(
        clientScopes: Set<String>,
        requestedScopes: Set<String>,
    ): Set<OAuthScope> {
        val scopesToGrant =
            if (requestedScopes.isEmpty()) {
                clientScopes
            } else {
                requestedScopes.intersect(clientScopes)
            }

        return stringsToScopes(scopesToGrant)
    }

    // openid는 tb_oauth_scope에 없는 프로토콜 지시자라 DB 조회 대상에서 뺀다.
    // 넣은 채로 조회하면 "권한 데이터가 잘못되었습니다" 500이 난다.
    // 응답 scope에는 openid도 그대로 되돌려준다. SP가 요청한 scope가
    // 부여됐는지 확인하는 근거이기 때문이다.
    private fun formatScopes(
        grantedScopes: Set<OAuthScope>,
        requestedScopes: Set<String>,
    ): String {
        val scopeNames = grantedScopes.map { it.scope }
        val withOpenid =
            if (OAuthScope.OPENID in requestedScopes) listOf(OAuthScope.OPENID) + scopeNames else scopeNames
        return withOpenid.joinToString(" ")
    }

    private fun stringsToScopes(strings: Set<String>): Set<OAuthScope> {
        val permissionScopes = strings - OAuthScope.OPENID
        val appIds = permissionScopes.map { it.substringBefore(':') }.toSet()
        val fetched =
            oauthScopeJpaRepository
                .findAllByApplicationIdIn(appIds)
                .associateBy { "${it.application.id}:${it.scopeName}" }

        return permissionScopes
            .map { scopeStr ->
                val entity = fetched[scopeStr]
                if (entity == null) {
                    logger().error("Failed to issue OAuth token, OAuthScope not found in DB for scopeStr {}", scopeStr)
                    throw ExpectedException("Client에서 가지고 있는 OAuth 권한 범위 데이터가 잘못되었습니다. 관리자에게 문의하세요.", HttpStatus.INTERNAL_SERVER_ERROR)
                }
                OAuthScope(entity.application.id, entity.scopeName, entity.description)
            }.toSet()
    }

    // 처음부터 openid만 동의받은 경우는 client 변경과 무관하므로, 권한 scope가 있었다가 모두 빠진 경우만 해당한다.
    private fun lostAllPermissionScopes(
        grantedScopes: Set<String>,
        allowedScopes: Set<String>,
    ): Boolean = (grantedScopes - OAuthScope.OPENID).isNotEmpty() && (allowedScopes - OAuthScope.OPENID).isEmpty()

    private fun revokeAllFamilies(
        email: String,
        clientId: String,
    ) {
        oauthRefreshTokenRedisRepository.deleteAll(
            oauthRefreshTokenRedisRepository.findAllByEmailAndClientId(email, clientId),
        )
    }

    // 새 family가 들어갈 자리를 남기고, 가장 오래전에 발급되거나 갱신된 family부터 폐기한다.
    private fun evictOldestFamilies(
        email: String,
        clientId: String,
    ) {
        val evicted =
            oauthRefreshTokenRedisRepository
                .findAllByEmailAndClientId(email, clientId)
                .sortedByDescending { it.issuedAt }
                .drop(MAX_FAMILIES_PER_CLIENT - 1)
        oauthRefreshTokenRedisRepository.deleteAll(evicted)
    }

    private fun saveRefreshToken(
        email: String,
        clientId: String,
        familyId: String,
        token: String,
        scopes: Set<String>,
    ) {
        val ttlSeconds = jwtEnvironment.refreshTokenExpiration / 1000
        val entity =
            OauthRefreshTokenRedisEntity.of(
                email = email,
                clientId = clientId,
                familyId = familyId,
                token = token,
                scopes = scopes,
                ttl = ttlSeconds,
            )
        oauthRefreshTokenRedisRepository.save(entity)
    }

    private fun validateClientCredentials(reqDto: Oauth2TokenReqDto) {
        if (reqDto.clientId.isNullOrBlank()) {
            throw OAuthException.InvalidRequest("client_id 파라미터가 필요합니다.")
        }
        if (reqDto.clientSecret.isNullOrBlank()) {
            throw OAuthException.InvalidRequest("client_secret 파라미터가 필요합니다.")
        }
    }

    private companion object {
        const val MAX_FAMILIES_PER_CLIENT = 10
    }
}
