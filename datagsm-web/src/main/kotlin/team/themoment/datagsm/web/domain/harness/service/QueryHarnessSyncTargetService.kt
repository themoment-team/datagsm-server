package team.themoment.datagsm.web.domain.harness.service

import team.themoment.datagsm.common.domain.harness.dto.response.HarnessSyncTargetListResDto

interface QueryHarnessSyncTargetService {
    fun execute(token: String?): HarnessSyncTargetListResDto
}
