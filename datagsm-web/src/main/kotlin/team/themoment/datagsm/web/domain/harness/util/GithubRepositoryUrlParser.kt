package team.themoment.datagsm.web.domain.harness.util

import team.themoment.datagsm.web.domain.harness.dto.internal.GithubRepositoryRef

/** 프로젝트에 등록된 레포 URL에서 GitHub 레포를 읽는다 */
object GithubRepositoryUrlParser {
    private val REPOSITORY_URL =
        Regex(
            "^(?:https?://)?(?:www\\.)?github\\.com/" +
                "([A-Za-z0-9](?:[A-Za-z0-9-]{0,38}))/" +
                "([A-Za-z0-9._-]{1,100}?)(?:\\.git)?/?$",
            RegexOption.IGNORE_CASE,
        )

    private val REPOSITORY_PREFIX =
        Regex(
            "^(?:https?://)?(?:www\\.)?github\\.com/" +
                "([A-Za-z0-9](?:[A-Za-z0-9-]{0,38}))/" +
                "([A-Za-z0-9._-]{1,100}?)(?:\\.git)?(?:[/?#].*)?$",
            RegexOption.IGNORE_CASE,
        )
    private val HTTP_URL = Regex("^https?://\\S+$", RegexOption.IGNORE_CASE)

    /** `github.com/<owner>/<repo>/tree/main`처럼 하위 경로가 붙은 주소에서 앞의 레포 부분만 읽는다 */
    fun parseRepositoryPrefix(url: String): GithubRepositoryRef? {
        val match = REPOSITORY_PREFIX.matchEntire(url.trim()) ?: return null
        val (owner, repo) = match.destructured
        if (repo == "." || repo == "..") return null
        return GithubRepositoryRef(owner, repo)
    }

    /** 화면에 링크로 보여줘도 되는 http(s) 주소인지 확인한다. `javascript:` 같은 값을 걸러낸다 */
    fun isHttpUrl(url: String): Boolean = HTTP_URL.matches(url.trim())

    /**
     * `github.com/<owner>/<repo>` 형식만 GitHub 레포로 인정한다.
     * 하위 경로(`/tree/main` 등), 쿼리, 다른 호스트는 레포를 특정할 수 없다고 보고 무시한다. 하위 경로가 붙은 주소는 [parseRepositoryPrefix]로 읽는다.
     */
    fun parse(url: String): GithubRepositoryRef? {
        val match = REPOSITORY_URL.matchEntire(url.trim()) ?: return null
        val (owner, repo) = match.destructured
        if (repo == "." || repo == "..") return null
        return GithubRepositoryRef(owner, repo)
    }

    /** 같은 레포를 가리키는 URL이 여러 개면 처음 나온 것만 남긴다 */
    fun parseAll(urls: Iterable<String>): List<GithubRepositoryRef> =
        urls
            .mapNotNull { parse(it) }
            .distinctBy { it.normalizedFullName }
}
