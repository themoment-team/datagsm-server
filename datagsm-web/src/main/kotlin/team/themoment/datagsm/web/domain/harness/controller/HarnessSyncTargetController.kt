package team.themoment.datagsm.web.domain.harness.controller

import io.swagger.v3.oas.annotations.Hidden
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import team.themoment.datagsm.common.domain.harness.dto.response.HarnessSyncTargetListResDto
import team.themoment.datagsm.web.domain.harness.service.QueryHarnessSyncTargetService

/** 동기화 워크플로 전용 API. 로그인 대신 공유 토큰으로 인증하므로 문서에 노출하지 않는다 */
@Hidden
@RestController
@RequestMapping("/v1/harness/sync-targets")
class HarnessSyncTargetController(
    private val queryHarnessSyncTargetService: QueryHarnessSyncTargetService,
) {
    companion object {
        const val SYNC_TOKEN_HEADER = "X-Harness-Sync-Token"
    }

    @GetMapping
    fun getSyncTargets(
        @RequestHeader(SYNC_TOKEN_HEADER, required = false) token: String?,
    ): HarnessSyncTargetListResDto = queryHarnessSyncTargetService.execute(token)
}
