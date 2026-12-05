package team.themoment.datagsm.common.domain.harness.dto.response

import io.swagger.v3.oas.annotations.media.Schema

/** 동기화 워크플로 전용 응답이라 프론트 타입으로 내보내지 않는다 */
data class HarnessSyncTargetListResDto(
    @field:Schema(description = "전체 레포지토리 수", example = "2")
    val totalElements: Int,
    @field:Schema(description = "DataGSM 프로젝트에 등록된 레포지토리. 소문자 owner/repo 형식", example = "[\"themoment-team/datagsm-server\"]")
    val repositories: List<String>,
)
