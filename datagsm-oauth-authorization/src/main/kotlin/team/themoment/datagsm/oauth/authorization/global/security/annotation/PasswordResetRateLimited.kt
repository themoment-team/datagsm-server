package team.themoment.datagsm.oauth.authorization.global.security.annotation

@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
annotation class PasswordResetRateLimited(
    val type: PasswordResetRateLimitType,
)

enum class PasswordResetRateLimitType(
    val bucketPrefix: String,
) {
    SEND_EMAIL("rate_limit:password_reset:send:"),
    CHECK_CODE("rate_limit:password_reset:check:"),
    MODIFY_PASSWORD("rate_limit:password_reset:modify:"),
    SIGNUP_SEND_EMAIL("rate_limit:signup:send:"),
    SIGNUP_CHECK_CODE("rate_limit:signup:check:"),
    LOGIN("rate_limit:login:"),
    MFA_SEND("rate_limit:mfa:send:"),
    MFA_VERIFY("rate_limit:mfa:verify:"),

    // 로그인은 비밀번호만, 재설정은 메일함만 있어도 시도할 수 있어, 서로의 한도를 깎지 못하게 용도별로 센다.
    MFA_LOGIN_SEND("rate_limit:mfa_login:send:"),
    MFA_LOGIN_VERIFY("rate_limit:mfa_login:verify:"),
    MFA_PASSWORD_RESET_VERIFY("rate_limit:mfa_password_reset:verify:"),
}
