package team.themoment.datagsm.web.domain.harness.service

import team.themoment.datagsm.common.domain.harness.dto.request.PreviewHarnessConfigReqDto
import team.themoment.datagsm.common.domain.harness.dto.response.HarnessConfigPreviewResDto

interface PreviewHarnessConfigService {
    fun execute(
        owner: String,
        repo: String,
        reqDto: PreviewHarnessConfigReqDto,
    ): HarnessConfigPreviewResDto
}
