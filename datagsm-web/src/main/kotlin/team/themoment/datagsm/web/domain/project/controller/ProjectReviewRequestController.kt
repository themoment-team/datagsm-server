package team.themoment.datagsm.web.domain.project.controller

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.ModelAttribute
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import team.themoment.datagsm.common.domain.project.dto.request.QueryProjectReviewRequestReqDto
import team.themoment.datagsm.common.domain.project.dto.response.ProjectReviewRequestListResDto
import team.themoment.datagsm.web.domain.project.service.QueryProjectReviewRequestService

@Tag(name = "Project Review Request", description = "프로젝트 심사 통합 목록 관련 어드민 API")
@RestController
@RequestMapping("/v1/projects/review-requests")
class ProjectReviewRequestController(
    private val queryProjectReviewRequestService: QueryProjectReviewRequestService,
) {
    @Operation(
        summary = "프로젝트 심사 통합 목록 조회",
        description =
            "신규·수정·삭제 신청을 최근 신청순으로 한 번에 조회합니다. 상세 조회와 승인·거절은 type이 DELETION이면 " +
                "/v1/projects/deletion-requests, 그 외에는 /v1/projects/requests를 사용합니다. (ADMIN, ROOT 권한 필요)",
    )
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "조회 성공"),
            ApiResponse(responseCode = "400", description = "잘못된 요청 (검증 실패)", content = [Content()]),
            ApiResponse(responseCode = "401", description = "로그인 인증 정보가 없거나 유효하지 않음", content = [Content()]),
            ApiResponse(responseCode = "403", description = "ADMIN, ROOT 권한이 없음", content = [Content()]),
        ],
    )
    @GetMapping
    fun getProjectReviewRequests(
        @Valid @ModelAttribute queryReq: QueryProjectReviewRequestReqDto,
    ): ProjectReviewRequestListResDto = queryProjectReviewRequestService.execute(queryReq)
}
