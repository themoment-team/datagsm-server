package team.themoment.datagsm.web.domain.harness.service

import team.themoment.datagsm.common.domain.harness.dto.response.HarnessRepositoryDetailResDto

interface QueryHarnessRepositoryDetailService {
    fun execute(
        owner: String,
        repo: String,
    ): HarnessRepositoryDetailResDto
}
