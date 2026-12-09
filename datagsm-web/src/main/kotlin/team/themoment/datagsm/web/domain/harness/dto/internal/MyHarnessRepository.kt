package team.themoment.datagsm.web.domain.harness.dto.internal

import team.themoment.datagsm.common.domain.harness.dto.response.HarnessProjectResDto

/** 내가 신청자이거나 참여자인 프로젝트에 등록된 레포 주소. 하네스를 쓸 수 있는 GitHub 레포와 그렇지 않은 주소로 나눈다 */
data class MyHarnessRepositories(
    val github: List<MyHarnessRepository>,
    val unsupported: List<MyUnsupportedRepository>,
)

/** 내가 신청자이거나 참여자인 프로젝트에 등록된 GitHub 레포 */
data class MyHarnessRepository(
    val repository: GithubRepositoryRef,
    val projects: List<HarnessProjectResDto>,
)

/** `github.com/<owner>/<repo>` 형식이 아니어서 하네스를 쓸 수 없는 주소. GitLab 등 다른 저장소나 하위 경로가 붙은 주소다 */
data class MyUnsupportedRepository(
    val url: String,
    val projects: List<HarnessProjectResDto>,
)
