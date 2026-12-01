package team.themoment.datagsm.web.global.thirdparty.github

import org.springframework.http.HttpHeaders
import org.springframework.http.HttpRequest
import org.springframework.http.HttpStatus
import org.springframework.http.client.ClientHttpResponse
import org.springframework.stereotype.Component
import org.springframework.web.client.RestClient
import org.springframework.web.client.body
import team.themoment.datagsm.web.global.thirdparty.github.dto.GithubInstallationApiResponse
import team.themoment.datagsm.web.global.thirdparty.github.dto.GithubInstallationTokenApiResponse
import team.themoment.datagsm.web.global.thirdparty.github.dto.GithubRepositoryApiResponse
import team.themoment.sdk.exception.ExpectedException
import team.themoment.sdk.logging.logger.logger

/**
 * GitHub REST API 호출. 404의 의미가 호출마다 달라(App 미설치, 파일 없음 등) 공통 Feign 오류 변환 대신 호출별로 처리한다.
 * 인증 토큰은 호출하는 쪽이 넘기며, 토큰 발급과 캐시는 [GithubAppTokenProvider]가 맡는다.
 */
@Component
class GithubApiClient(
    restClientBuilder: RestClient.Builder,
) {
    private val restClient: RestClient =
        restClientBuilder
            .baseUrl(BASE_URL)
            .defaultHeader(HttpHeaders.ACCEPT, JSON_MEDIA_TYPE)
            .defaultHeader(API_VERSION_HEADER, API_VERSION)
            .build()

    companion object {
        const val BASE_URL = "https://api.github.com"
        private const val JSON_MEDIA_TYPE = "application/vnd.github+json"
        private const val RAW_MEDIA_TYPE = "application/vnd.github.raw+json"
        private const val API_VERSION_HEADER = "X-GitHub-Api-Version"
        private const val API_VERSION = "2022-11-28"
        private const val ERROR_BODY_LOG_LIMIT = 300
    }

    /** App이 레포에 설치되어 있지 않으면 null을 돌려준다. App JWT로 호출한다. */
    fun findRepositoryInstallation(
        appJwt: String,
        owner: String,
        repo: String,
    ): GithubInstallationApiResponse? =
        restClient
            .get()
            .uri("/repos/{owner}/{repo}/installation", owner, repo)
            .headers { it.setBearerAuth(appJwt) }
            .exchange { request, response ->
                when {
                    response.statusCode.value() == HttpStatus.NOT_FOUND.value() -> null
                    response.statusCode.isError -> throw upstreamFailure(request, response)
                    else -> response.bodyTo(GithubInstallationApiResponse::class.java)
                }
            }

    fun createInstallationToken(
        appJwt: String,
        installationId: Long,
    ): GithubInstallationTokenApiResponse =
        restClient
            .post()
            .uri("/app/installations/{installationId}/access_tokens", installationId)
            .headers { it.setBearerAuth(appJwt) }
            .retrieve()
            .onStatus({ it.isError }) { request, response -> throw upstreamFailure(request, response) }
            .body<GithubInstallationTokenApiResponse>()
            ?: throw emptyResponse()

    fun getRepository(
        token: String,
        owner: String,
        repo: String,
    ): GithubRepositoryApiResponse =
        restClient
            .get()
            .uri("/repos/{owner}/{repo}", owner, repo)
            .headers { it.setBearerAuth(token) }
            .exchange { request, response ->
                when {
                    response.statusCode.value() == HttpStatus.NOT_FOUND.value() ->
                        throw ExpectedException("GitHub 레포지토리를 찾을 수 없습니다.", HttpStatus.NOT_FOUND)
                    response.statusCode.isError -> throw upstreamFailure(request, response)
                    else -> response.bodyTo(GithubRepositoryApiResponse::class.java) ?: throw emptyResponse()
                }
            }

    /** 파일이 없으면 null을 돌려준다. `path`는 레포 루트 기준 경로다. */
    fun findFileContent(
        token: String,
        owner: String,
        repo: String,
        path: String,
        ref: String,
    ): String? =
        restClient
            .get()
            .uri { builder ->
                builder
                    .pathSegment("repos", owner, repo, "contents", *path.split("/").toTypedArray())
                    .queryParam("ref", "{ref}")
                    .build(ref)
            }.headers {
                it.setBearerAuth(token)
                it.set(HttpHeaders.ACCEPT, RAW_MEDIA_TYPE)
            }.exchange { request, response ->
                when {
                    response.statusCode.value() == HttpStatus.NOT_FOUND.value() -> null
                    response.statusCode.isError -> throw upstreamFailure(request, response)
                    else -> response.bodyTo(String::class.java).orEmpty()
                }
            }

    private fun upstreamFailure(
        request: HttpRequest,
        response: ClientHttpResponse,
    ): ExpectedException {
        // GitHub은 권한 부족, 호출 제한 등 원인을 본문의 message로 알려주므로 앞부분을 함께 남긴다
        val body =
            runCatching { response.body.readNBytes(ERROR_BODY_LOG_LIMIT).toString(Charsets.UTF_8) }
                .getOrDefault("")
        logger().error(
            "Failed to call GitHub API {} {} with status {} and body {}",
            request.method,
            request.uri.path,
            response.statusCode.value(),
            body,
        )
        return ExpectedException("GitHub 요청을 처리하지 못했습니다.", HttpStatus.BAD_GATEWAY)
    }

    private fun emptyResponse(): ExpectedException {
        logger().error("Received empty response body from GitHub API")
        return ExpectedException("GitHub 요청을 처리하지 못했습니다.", HttpStatus.BAD_GATEWAY)
    }
}
