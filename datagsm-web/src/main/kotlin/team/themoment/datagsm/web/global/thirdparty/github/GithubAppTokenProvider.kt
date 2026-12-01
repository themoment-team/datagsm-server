package team.themoment.datagsm.web.global.thirdparty.github

import io.jsonwebtoken.Jwts
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import team.themoment.datagsm.web.global.data.HarnessEnvironment
import team.themoment.sdk.exception.ExpectedException
import team.themoment.sdk.logging.logger.logger
import java.security.GeneralSecurityException
import java.security.PrivateKey
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.Date
import java.util.concurrent.ConcurrentHashMap

/**
 * GitHub App JWT와 설치 토큰을 발급한다. 한 화면 요청에서도 레포마다 토큰이 필요해 만료 전까지 캐시한다.
 */
@Component
class GithubAppTokenProvider(
    private val harnessEnvironment: HarnessEnvironment,
    private val githubApiClient: GithubApiClient,
    private val clock: Clock = Clock.systemUTC(),
) {
    private val privateKey: PrivateKey by lazy { readPrivateKey() }
    private val installationTokens = ConcurrentHashMap<Long, CachedToken>()
    private val installationLocks = ConcurrentHashMap<Long, Any>()

    @Volatile
    private var appJwt: CachedToken? = null

    companion object {
        // GitHub은 서버 시계가 조금 앞서도 거부하지 않도록 발급 시각을 과거로 당기라고 안내한다
        private val ISSUED_AT_SKEW = Duration.ofSeconds(60)

        // GitHub이 허용하는 최대 유효 기간은 10분이다
        private val APP_JWT_LIFETIME = Duration.ofMinutes(9)
        private val REFRESH_MARGIN = Duration.ofMinutes(1)
        private val INSTALLATION_TOKEN_REFRESH_MARGIN = Duration.ofMinutes(5)
    }

    fun getAppJwt(): String {
        val now = clock.instant()
        appJwt?.takeIf { it.isValidAt(now, REFRESH_MARGIN) }?.let { return it.value }

        val expiresAt = now.plus(APP_JWT_LIFETIME)
        val token =
            Jwts
                .builder()
                .issuer(requireConfiguredApp().id)
                .issuedAt(Date.from(now.minus(ISSUED_AT_SKEW)))
                .expiration(Date.from(expiresAt))
                .signWith(privateKey, Jwts.SIG.RS256)
                .compact()
        appJwt = CachedToken(token, expiresAt)
        return token
    }

    fun getInstallationToken(installationId: Long): String {
        val now = clock.instant()
        findValidInstallationToken(installationId, now)?.let { return it }

        // 화면 하나가 여러 레포를 동시에 조회해도 같은 설치에 토큰을 한 번만 발급하도록 설치별로 발급 구간을 직렬화한다
        synchronized(installationLocks.computeIfAbsent(installationId) { Any() }) {
            findValidInstallationToken(installationId, clock.instant())?.let { return it }
            val response = githubApiClient.createInstallationToken(getAppJwt(), installationId)
            installationTokens[installationId] = CachedToken(response.token, response.expiresAt)
            return response.token
        }
    }

    private fun findValidInstallationToken(
        installationId: Long,
        now: Instant,
    ): String? =
        installationTokens[installationId]
            ?.takeIf { it.isValidAt(now, INSTALLATION_TOKEN_REFRESH_MARGIN) }
            ?.value

    private fun requireConfiguredApp(): HarnessEnvironment.GithubApp {
        val githubApp = harnessEnvironment.githubApp
        if (!githubApp.isConfigured) {
            throw ExpectedException("AI 하네스 GitHub App이 설정되지 않았습니다.", HttpStatus.SERVICE_UNAVAILABLE)
        }
        return githubApp
    }

    private fun readPrivateKey(): PrivateKey {
        val pem = requireConfiguredApp().privateKey
        return try {
            GithubPrivateKeyReader.read(pem)
        } catch (e: IllegalArgumentException) {
            throw invalidPrivateKey(e)
        } catch (e: GeneralSecurityException) {
            throw invalidPrivateKey(e)
        }
    }

    private fun invalidPrivateKey(cause: Exception): ExpectedException {
        logger().error("Failed to read GitHub App private key", cause)
        return ExpectedException("AI 하네스 GitHub App이 설정되지 않았습니다.", HttpStatus.SERVICE_UNAVAILABLE)
    }

    private data class CachedToken(
        val value: String,
        val expiresAt: Instant,
    ) {
        fun isValidAt(
            now: Instant,
            margin: Duration,
        ): Boolean = now.plus(margin).isBefore(expiresAt)
    }
}
