package team.themoment.datagsm.web.domain.harness.util

import team.themoment.datagsm.web.domain.harness.dto.internal.GithubRepositoryRef

/**
 * 프로젝트에 등록된 레포 URL 중 `github.com/<owner>/<repo>` 형식만 GitHub 레포로 인정한다.
 * 하위 경로(`/tree/main` 등), 쿼리, 다른 호스트는 레포를 특정할 수 없다고 보고 무시한다.
 */
object GithubRepositoryUrlParser {
    private val REPOSITORY_URL =
        Regex(
            "^(?:https?://)?(?:www\\.)?github\\.com/" +
                "([A-Za-z0-9](?:[A-Za-z0-9-]{0,38}))/" +
                "([A-Za-z0-9._-]{1,100}?)(?:\\.git)?/?$",
            RegexOption.IGNORE_CASE,
        )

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
