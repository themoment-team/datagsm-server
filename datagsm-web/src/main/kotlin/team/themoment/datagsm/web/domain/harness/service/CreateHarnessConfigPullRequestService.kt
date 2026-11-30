package team.themoment.datagsm.web.domain.harness.service

import team.themoment.datagsm.common.domain.harness.dto.request.CreateHarnessConfigPullRequestReqDto
import team.themoment.datagsm.common.domain.harness.dto.response.HarnessPullRequestResDto

interface CreateHarnessConfigPullRequestService {
    fun execute(
        owner: String,
        repo: String,
        reqDto: CreateHarnessConfigPullRequestReqDto,
    ): HarnessPullRequestResDto
}
