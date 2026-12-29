package team.themoment.datagsm.web.global.security.mfa

import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.stereotype.Component
import org.springframework.web.method.HandlerMethod
import org.springframework.web.servlet.HandlerInterceptor

@Component
class RequireMfaInterceptor(
    private val mfaGuard: MfaGuard,
) : HandlerInterceptor {
    override fun preHandle(
        request: HttpServletRequest,
        response: HttpServletResponse,
        handler: Any,
    ): Boolean {
        if (handler is HandlerMethod && handler.hasMethodAnnotation(RequireMfa::class.java)) {
            mfaGuard.require()
        }
        return true
    }
}
