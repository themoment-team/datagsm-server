package team.themoment.datagsm.web.domain.serverstatus.client

import org.springframework.http.client.SimpleClientHttpRequestFactory
import org.springframework.stereotype.Component
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException
import team.themoment.datagsm.web.domain.serverstatus.dto.internal.HealthCheckResult
import team.themoment.datagsm.web.global.data.ServerHealthCheckEnvironment

@Component
class ServerHealthCheckClient(
    serverHealthCheckEnvironment: ServerHealthCheckEnvironment,
) {
    private val restClient: RestClient =
        RestClient
            .builder()
            .requestFactory(
                SimpleClientHttpRequestFactory().apply {
                    setConnectTimeout(serverHealthCheckEnvironment.timeout)
                    setReadTimeout(serverHealthCheckEnvironment.timeout)
                },
            ).build()

    fun check(url: String): HealthCheckResult {
        val startedAt = System.nanoTime()
        val success =
            try {
                restClient
                    .get()
                    .uri(url)
                    .retrieve()
                    .toBodilessEntity()
                true
            } catch (e: RestClientException) {
                false
            }
        val responseTimeMs = (System.nanoTime() - startedAt) / 1_000_000
        return HealthCheckResult(success = success, responseTimeMs = responseTimeMs)
    }
}
