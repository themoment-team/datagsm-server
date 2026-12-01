package team.themoment.datagsm.web.domain.harness.service

import team.themoment.datagsm.common.domain.harness.dto.response.HarnessInstallUrlResDto

interface QueryHarnessInstallUrlService {
    fun execute(
        owner: String,
        repo: String,
    ): HarnessInstallUrlResDto
}
