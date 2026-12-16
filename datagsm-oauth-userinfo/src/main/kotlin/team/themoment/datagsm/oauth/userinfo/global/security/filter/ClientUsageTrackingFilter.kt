package team.themoment.datagsm.oauth.userinfo.global.security.filter

import jakarta.servlet.DispatcherType
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.web.filter.OncePerRequestFilter
import team.themoment.datagsm.oauth.userinfo.domain.userinfo.service.ClientUsageRecorder
import team.themoment.datagsm.oauth.userinfo.global.security.authentication.OauthAuthenticationToken

class ClientUsageTrackingFilter(
    private val recorder: ClientUsageRecorder,
) : OncePerRequestFilter() {
    override fun shouldNotFilter(request: HttpServletRequest): Boolean =
        request.dispatcherType != DispatcherType.REQUEST ||
            request.method != "GET" ||
            request.requestURI != "${request.contextPath}/userinfo"

    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain,
    ) {
        val authentication = SecurityContextHolder.getContext().authentication as? OauthAuthenticationToken
        if (authentication?.isAuthenticated != true) {
            filterChain.doFilter(request, response)
            return
        }

        val clientId = authentication.principal.clientId
        val status =
            try {
                filterChain.doFilter(request, response)
                response.status
            } catch (exception: Exception) {
                val errorStatus = if (response.isCommitted) response.status else HttpServletResponse.SC_INTERNAL_SERVER_ERROR
                record(request, clientId, errorStatus)
                throw exception
            }
        record(request, clientId, status)
    }

    private fun record(
        request: HttpServletRequest,
        clientId: String,
        status: Int,
    ) {
        recorder.record(clientId, status, request.getAttribute(PEAK_BASIS_POINTS_ATTRIBUTE) as? Int)
    }

    companion object {
        const val PEAK_BASIS_POINTS_ATTRIBUTE = "team.themoment.datagsm.userinfo.peakBasisPoints"
    }
}
