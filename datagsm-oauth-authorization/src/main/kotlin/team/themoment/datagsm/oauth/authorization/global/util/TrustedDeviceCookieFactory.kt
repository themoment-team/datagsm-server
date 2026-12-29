package team.themoment.datagsm.oauth.authorization.global.util

import org.springframework.http.ResponseCookie
import team.themoment.datagsm.common.domain.mfa.entity.TrustedDeviceRedisEntity
import java.time.Duration

object TrustedDeviceCookieFactory {
    const val COOKIE_NAME = "datagsm_trusted_device"

    fun issued(
        token: String,
        secure: Boolean,
    ): ResponseCookie =
        ResponseCookie
            .from(COOKIE_NAME, token)
            .httpOnly(true)
            .secure(secure)
            .sameSite("Lax")
            .path("/v1/oauth")
            .maxAge(Duration.ofSeconds(TrustedDeviceRedisEntity.TTL_SECONDS))
            .build()
}
