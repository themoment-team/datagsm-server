package team.themoment.datagsm.openapi.global.security.filter

import jakarta.servlet.DispatcherType
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.web.filter.OncePerRequestFilter
import team.themoment.datagsm.common.global.usage.UsageCharge
import team.themoment.datagsm.openapi.global.security.authentication.ApiKeyAuthenticationToken
import team.themoment.datagsm.openapi.global.security.service.ApiKeyUsageRecorder

class ApiKeyUsageTrackingFilter(
    private val recorder: ApiKeyUsageRecorder,
) : OncePerRequestFilter() {
    override fun shouldNotFilter(request: HttpServletRequest): Boolean = request.dispatcherType != DispatcherType.REQUEST

    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain,
    ) {
        val authentication = SecurityContextHolder.getContext().authentication as? ApiKeyAuthenticationToken
        val apiKeyId = authentication?.principal?.apiKey?.id
        if (authentication?.isAuthenticated != true || apiKeyId == null) {
            filterChain.doFilter(request, response)
            return
        }

        val status =
            try {
                filterChain.doFilter(request, response)
                response.status
            } catch (exception: Exception) {
                val errorStatus = if (response.isCommitted) response.status else HttpServletResponse.SC_INTERNAL_SERVER_ERROR
                record(request, apiKeyId, errorStatus)
                throw exception
            }
        record(request, apiKeyId, status)
    }

    private fun record(
        request: HttpServletRequest,
        apiKeyId: Long,
        status: Int,
    ) {
        recorder.record(apiKeyId, status, request.getAttribute(CHARGE_ATTRIBUTE) as? UsageCharge)
    }

    companion object {
        const val CHARGE_ATTRIBUTE = "team.themoment.datagsm.openapi.usageCharge"
    }
}
