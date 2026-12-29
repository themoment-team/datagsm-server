package team.themoment.datagsm.web.global.security.mfa

/**
 * 최근 10분 안에 추가 인증을 마친 access token으로만 호출할 수 있는 컨트롤러 메서드에 붙인다.
 * @see RequireMfaInterceptor
 */
@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
annotation class RequireMfa
