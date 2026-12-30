package team.themoment.datagsm.openapi.global.security.filter

import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.web.filter.OncePerRequestFilter
import team.themoment.datagsm.common.domain.auth.entity.ApiKey
import team.themoment.datagsm.openapi.global.security.authentication.ApiKeyAuthenticationToken
import team.themoment.datagsm.openapi.global.security.service.RateLimitService
import team.themoment.sdk.response.CommonApiResponse
import tools.jackson.databind.ObjectMapper
import kotlin.math.roundToInt

class RateLimitFilter(
    private val rateLimitService: RateLimitService,
    private val objectMapper: ObjectMapper,
) : OncePerRequestFilter() {
    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain,
    ) {
        val authentication = SecurityContextHolder.getContext().authentication
        if (authentication == null || authentication !is ApiKeyAuthenticationToken) {
            filterChain.doFilter(request, response)
            return
        }

        val apiKey = authentication.principal.apiKey
        if (isExcludedFromRateLimit(apiKey)) {
            filterChain.doFilter(request, response)
            return
        }

        val result = rateLimitService.tryConsumeAndReturnRemaining(apiKey)
        val capacity = apiKey.rateLimitCapacity
        if (result.rateLimitEnabled && capacity > 0) {
            val remaining = result.remainingTokens.coerceIn(0L, capacity)
            val peakBasisPoints = ((capacity - remaining).toDouble() / capacity * 10_000).roundToInt()
            request.setAttribute(ApiKeyUsageTrackingFilter.PEAK_BASIS_POINTS_ATTRIBUTE, peakBasisPoints)
        }
        response.setHeader("X-RateLimit-Limit", capacity.toString())
        response.setHeader("X-RateLimit-Remaining", result.remainingTokens.toString())

        if (!result.consumed) {
            response.status = HttpStatus.TOO_MANY_REQUESTS.value()
            response.characterEncoding = "UTF-8"
            response.contentType = MediaType.APPLICATION_JSON_VALUE
            response.setHeader(HttpHeaders.RETRY_AFTER, result.secondsToWaitForRefill.toString())
            val errorResponse =
                CommonApiResponse.error(
                    "API 요청 제한을 초과했습니다. ${result.secondsToWaitForRefill}초 후에 다시 시도해주세요.",
                    HttpStatus.TOO_MANY_REQUESTS,
                )
            response.writer.write(objectMapper.writeValueAsString(errorResponse))
            return
        }
        filterChain.doFilter(request, response)
    }

    private fun isExcludedFromRateLimit(apiKey: ApiKey): Boolean = apiKey.scopes.any { it.startsWith("admin:") || it == "*:*" }
}
