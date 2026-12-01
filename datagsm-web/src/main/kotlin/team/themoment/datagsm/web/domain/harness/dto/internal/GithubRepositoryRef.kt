package team.themoment.datagsm.web.domain.harness.dto.internal

data class GithubRepositoryRef(
    val owner: String,
    val repo: String,
) {
    val fullName: String
        get() = "$owner/$repo"

    // GitHub은 owner/repo 이름의 대소문자를 구분하지 않으므로 같은 레포인지 비교할 때 쓴다
    val normalizedFullName: String
        get() = fullName.lowercase()
}
