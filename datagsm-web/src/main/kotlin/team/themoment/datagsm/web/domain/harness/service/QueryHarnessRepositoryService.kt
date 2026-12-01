package team.themoment.datagsm.web.domain.harness.service

import team.themoment.datagsm.common.domain.harness.dto.response.HarnessRepositoryListResDto

interface QueryHarnessRepositoryService {
    fun execute(): HarnessRepositoryListResDto
}
