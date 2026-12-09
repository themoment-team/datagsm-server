package team.themoment.datagsm.web.global.thirdparty.github

import org.springframework.http.HttpHeaders
import org.springframework.http.HttpRequest
import org.springframework.http.HttpStatus
import org.springframework.http.client.ClientHttpResponse
import org.springframework.stereotype.Component
import org.springframework.web.client.RestClient
import org.springframework.web.client.body
import team.themoment.datagsm.web.global.thirdparty.github.dto.GithubAccountApiResponse
import team.themoment.datagsm.web.global.thirdparty.github.dto.GithubAppApiResponse
import team.themoment.datagsm.web.global.thirdparty.github.dto.GithubBranchApiResponse
import team.themoment.datagsm.web.global.thirdparty.github.dto.GithubContentApiResponse
import team.themoment.datagsm.web.global.thirdparty.github.dto.GithubGitRefApiResponse
import team.themoment.datagsm.web.global.thirdparty.github.dto.GithubInstallationApiResponse
import team.themoment.datagsm.web.global.thirdparty.github.dto.GithubInstallationTokenApiResponse
import team.themoment.datagsm.web.global.thirdparty.github.dto.GithubPullRequestApiResponse
import team.themoment.datagsm.web.global.thirdparty.github.dto.GithubRepositoryApiResponse
import team.themoment.datagsm.web.global.thirdparty.github.dto.GithubWorkflowDispatchApiResponse
import team.themoment.datagsm.web.global.thirdparty.github.dto.GithubWorkflowRunApiResponse
import team.themoment.datagsm.web.global.thirdparty.github.dto.GithubWorkflowRunListApiResponse
import team.themoment.sdk.exception.ExpectedException
import team.themoment.sdk.logging.logger.logger
import java.util.Base64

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
        private const val PAGE_SIZE = 100
        private const val MAX_BRANCH_PAGES = 10
        private const val ERROR_BODY_LOG_LIMIT = 300
        private val ACTIONS_TOKEN_FAILURE_STATUSES = setOf(401, 403, 404)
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
        findRepository(token, owner, repo)
            ?: throw ExpectedException("GitHub 레포지토리를 찾을 수 없습니다.", HttpStatus.NOT_FOUND)

    /** 파일이 없으면 null을 돌려준다. `path`는 레포 루트 기준 경로이고, `ref`가 null이면 기본 브랜치에서 읽는다. 빠뜨리지 않도록 기본값을 두지 않는다 */
    fun findFileContent(
        token: String,
        owner: String,
        repo: String,
        path: String,
        ref: String?,
    ): String? =
        restClient
            .get()
            .uri { builder ->
                builder.pathSegment("repos", owner, repo, "contents", *path.split("/").toTypedArray())
                if (ref == null) {
                    builder.build()
                } else {
                    builder.queryParam("ref", "{ref}").build(ref)
                }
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

    /** 파일이 없으면 null을 돌려준다. 파일을 덮어쓸 때 필요한 blob sha를 얻는다 */
    fun findFileSha(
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
            }.headers { it.setBearerAuth(token) }
            .exchange { request, response ->
                when {
                    response.statusCode.value() == HttpStatus.NOT_FOUND.value() -> null
                    response.statusCode.isError -> throw upstreamFailure(request, response)
                    else -> response.bodyTo(GithubContentApiResponse::class.java)?.sha
                }
            }

    fun putFileContent(
        token: String,
        owner: String,
        repo: String,
        path: String,
        branch: String,
        message: String,
        content: String,
        sha: String?,
    ) {
        val body =
            buildMap {
                put("message", message)
                put("content", Base64.getEncoder().encodeToString(content.toByteArray(Charsets.UTF_8)))
                put("branch", branch)
                sha?.let { put("sha", it) }
            }
        restClient
            .put()
            .uri { it.pathSegment("repos", owner, repo, "contents", *path.split("/").toTypedArray()).build() }
            .headers { it.setBearerAuth(token) }
            .body(body)
            .retrieve()
            .onStatus({ it.isError }) { request, response -> throw upstreamFailure(request, response) }
            .toBodilessEntity()
    }

    /** 앱 설치 화면 주소에 쓰는 App slug. App JWT로 호출한다 */
    fun getApp(appJwt: String): GithubAppApiResponse =
        restClient
            .get()
            .uri("/app")
            .headers { it.setBearerAuth(appJwt) }
            .retrieve()
            .onStatus({ it.isError }) { request, response -> throw upstreamFailure(request, response) }
            .body<GithubAppApiResponse>()
            ?: throw emptyResponse()

    /** 사용자와 조직 모두 조회한다. 없으면 null을 돌려준다 */
    fun findAccount(
        token: String,
        login: String,
    ): GithubAccountApiResponse? =
        restClient
            .get()
            .uri("/users/{login}", login)
            .headers { it.setBearerAuth(token) }
            .exchange { request, response ->
                when {
                    response.statusCode.value() == HttpStatus.NOT_FOUND.value() -> null
                    response.statusCode.isError -> throw upstreamFailure(request, response)
                    else -> response.bodyTo(GithubAccountApiResponse::class.java)
                }
            }

    /** 토큰으로 볼 수 없는 레포(없는 레포, 권한 밖 비공개 레포)면 null을 돌려준다 */
    fun findRepository(
        token: String,
        owner: String,
        repo: String,
    ): GithubRepositoryApiResponse? =
        restClient
            .get()
            .uri("/repos/{owner}/{repo}", owner, repo)
            .headers { it.setBearerAuth(token) }
            .exchange { request, response ->
                when {
                    response.statusCode.value() == HttpStatus.NOT_FOUND.value() -> null
                    response.statusCode.isError -> throw upstreamFailure(request, response)
                    else -> response.bodyTo(GithubRepositoryApiResponse::class.java)
                }
            }

    /** [branch]에서 이 레포로 보낸 열린 PR이 있는지 확인한다. 열린 PR이 많아도 브랜치 이름으로 바로 찾는다 */
    fun hasOpenPullRequest(
        token: String,
        owner: String,
        repo: String,
        branch: String,
    ): Boolean =
        restClient
            .get()
            .uri { builder ->
                builder
                    .path("/repos/{owner}/{repo}/pulls")
                    .queryParam("state", "open")
                    .queryParam("head", "{head}")
                    .queryParam("per_page", 1)
                    .build(owner, repo, "$owner:$branch")
            }.headers { it.setBearerAuth(token) }
            .retrieve()
            .onStatus({ it.isError }) { request, response -> throw upstreamFailure(request, response) }
            .body<List<GithubPullRequestApiResponse>>()
            .orEmpty()
            .isNotEmpty()

    /** 생성 시각 내림차순으로 최근 PR 100개를 돌려준다 */
    fun listRecentPullRequests(
        token: String,
        owner: String,
        repo: String,
        state: String,
    ): List<GithubPullRequestApiResponse> =
        restClient
            .get()
            .uri { builder ->
                builder
                    .path("/repos/{owner}/{repo}/pulls")
                    .queryParam("state", state)
                    .queryParam("sort", "created")
                    .queryParam("direction", "desc")
                    .queryParam("per_page", PAGE_SIZE)
                    .build(owner, repo)
            }.headers { it.setBearerAuth(token) }
            .retrieve()
            .onStatus({ it.isError }) { request, response -> throw upstreamFailure(request, response) }
            .body<List<GithubPullRequestApiResponse>>()
            .orEmpty()

    /** 브랜치가 많은 레포에서 응답이 길어지지 않도록 [MAX_BRANCH_PAGES] 페이지까지만 읽는다 */
    fun listBranchNames(
        token: String,
        owner: String,
        repo: String,
    ): List<String> {
        val names = mutableListOf<String>()
        for (page in 1..MAX_BRANCH_PAGES) {
            val branches =
                restClient
                    .get()
                    .uri { builder ->
                        builder
                            .path("/repos/{owner}/{repo}/branches")
                            .queryParam("per_page", PAGE_SIZE)
                            .queryParam("page", page)
                            .build(owner, repo)
                    }.headers { it.setBearerAuth(token) }
                    .retrieve()
                    .onStatus({ it.isError }) { request, response -> throw upstreamFailure(request, response) }
                    .body<List<GithubBranchApiResponse>>()
                    .orEmpty()
            names += branches.map { it.name }
            if (branches.size < PAGE_SIZE) break
        }
        return names
    }

    /** 브랜치가 없으면 null을 돌려준다. 커밋이 없는 빈 레포면 GitHub이 409를 준다 */
    fun findBranchHeadSha(
        token: String,
        owner: String,
        repo: String,
        branch: String,
    ): String? =
        restClient
            .get()
            .uri { builder ->
                builder.pathSegment("repos", owner, repo, "git", "ref", "heads", *branch.split("/").toTypedArray()).build()
            }.headers { it.setBearerAuth(token) }
            .exchange { request, response ->
                when (response.statusCode.value()) {
                    HttpStatus.NOT_FOUND.value() -> null
                    HttpStatus.CONFLICT.value() ->
                        throw ExpectedException("커밋이 없는 레포지토리에는 설정 PR을 만들 수 없습니다.", HttpStatus.CONFLICT)
                    else ->
                        if (response.statusCode.isError) {
                            throw upstreamFailure(request, response)
                        } else {
                            response.bodyTo(GithubGitRefApiResponse::class.java)?.target?.sha
                        }
                }
            }

    fun createBranch(
        token: String,
        owner: String,
        repo: String,
        branch: String,
        sha: String,
    ) {
        restClient
            .post()
            .uri("/repos/{owner}/{repo}/git/refs", owner, repo)
            .headers { it.setBearerAuth(token) }
            .body(mapOf("ref" to "refs/heads/$branch", "sha" to sha))
            .retrieve()
            .onStatus({ it.isError }) { request, response -> throw upstreamFailure(request, response) }
            .toBodilessEntity()
    }

    fun deleteBranch(
        token: String,
        owner: String,
        repo: String,
        branch: String,
    ) {
        restClient
            .delete()
            .uri { builder ->
                builder.pathSegment("repos", owner, repo, "git", "refs", "heads", *branch.split("/").toTypedArray()).build()
            }.headers { it.setBearerAuth(token) }
            .retrieve()
            .onStatus({ it.isError }) { request, response -> throw upstreamFailure(request, response) }
            .toBodilessEntity()
    }

    fun createPullRequest(
        token: String,
        owner: String,
        repo: String,
        head: String,
        base: String,
        title: String,
        body: String,
    ): GithubPullRequestApiResponse =
        restClient
            .post()
            .uri("/repos/{owner}/{repo}/pulls", owner, repo)
            .headers { it.setBearerAuth(token) }
            .body(mapOf("title" to title, "head" to head, "base" to base, "body" to body))
            .retrieve()
            .onStatus({ it.isError }) { request, response -> throw upstreamFailure(request, response) }
            .body<GithubPullRequestApiResponse>()
            ?: throw emptyResponse()

    /** `workflow_dispatch` 워크플로를 실행하고, 만들어진 실행의 ID와 주소를 돌려받는다. */
    fun dispatchWorkflow(
        token: String,
        owner: String,
        repo: String,
        workflow: String,
        ref: String,
        inputs: Map<String, String>,
    ): GithubWorkflowDispatchApiResponse? =
        restClient
            .post()
            .uri("/repos/{owner}/{repo}/actions/workflows/{workflow}/dispatches", owner, repo, workflow)
            .headers { it.setBearerAuth(token) }
            .body(mapOf("ref" to ref, "inputs" to inputs, "return_run_details" to true))
            .retrieve()
            .onStatus({ it.isError }) { request, response -> throw actionsFailure(request, response) }
            .body<GithubWorkflowDispatchApiResponse>()

    /** `workflow_dispatch`로 실행된 최근 실행을 최신순으로 한 페이지 돌려준다. */
    fun listDispatchedWorkflowRuns(
        token: String,
        owner: String,
        repo: String,
        workflow: String,
    ): List<GithubWorkflowRunApiResponse> =
        restClient
            .get()
            .uri(
                "/repos/{owner}/{repo}/actions/workflows/{workflow}/runs?event=workflow_dispatch&per_page={perPage}",
                owner,
                repo,
                workflow,
                PAGE_SIZE,
            ).headers { it.setBearerAuth(token) }
            .retrieve()
            .onStatus({ it.isError }) { request, response -> throw actionsFailure(request, response) }
            .body<GithubWorkflowRunListApiResponse>()
            ?.workflowRuns
            ?: throw emptyResponse()

    /**
     * Actions API는 지금 동기화 전용 토큰으로만 부른다. 토큰이 만료·취소되었거나 권한이 없으면 다른 GitHub 장애와 구분되도록
     * 설정 문제(503)로 돌려준다.
     */
    private fun actionsFailure(
        request: HttpRequest,
        response: ClientHttpResponse,
    ): ExpectedException {
        val failure = upstreamFailure(request, response)
        if (response.statusCode.value() !in ACTIONS_TOKEN_FAILURE_STATUSES) return failure
        logger().error("Rejected harness sync token for GitHub Actions API {}", request.uri.path)
        return ExpectedException("지금 동기화를 사용할 수 없습니다.", HttpStatus.SERVICE_UNAVAILABLE)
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
