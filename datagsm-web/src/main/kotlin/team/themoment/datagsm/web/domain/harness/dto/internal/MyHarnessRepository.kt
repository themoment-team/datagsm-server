package team.themoment.datagsm.web.domain.harness.dto.internal

import team.themoment.datagsm.common.domain.harness.dto.response.HarnessProjectResDto

/** 내가 신청자이거나 참여자인 프로젝트에 등록된 GitHub 레포 */
data class MyHarnessRepository(
    val repository: GithubRepositoryRef,
    val projects: List<HarnessProjectResDto>,
)
