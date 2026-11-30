package team.themoment.datagsm.web.domain.harness.service

import team.themoment.datagsm.common.domain.harness.dto.response.HarnessBranchListResDto

interface QueryHarnessBranchService {
    fun execute(
        owner: String,
        repo: String,
    ): HarnessBranchListResDto
}
