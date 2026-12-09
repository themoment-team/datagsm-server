package team.themoment.datagsm.web.domain.harness.service

import team.themoment.datagsm.common.domain.harness.dto.response.HarnessSyncRunResDto

interface RequestHarnessSyncService {
    fun execute(
        owner: String,
        repo: String,
    ): HarnessSyncRunResDto
}
