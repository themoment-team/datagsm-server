package team.themoment.datagsm.web.domain.project.controller

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.ModelAttribute
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import team.themoment.datagsm.common.domain.project.dto.request.QueryProjectEditRequestReqDto
import team.themoment.datagsm.common.domain.project.dto.request.RejectProjectRequestReqDto
import team.themoment.datagsm.common.domain.project.dto.response.ProjectDeletionRequestListResDto
import team.themoment.datagsm.common.domain.project.dto.response.ProjectDeletionRequestResDto
import team.themoment.datagsm.web.domain.project.service.QueryProjectDeletionRequestService
import team.themoment.datagsm.web.domain.project.service.ReviewProjectDeletionRequestService
import team.themoment.datagsm.web.global.security.mfa.RequireMfa

@Tag(name = "Project Deletion Request", description = "프로젝트 삭제 신청 심사 관련 어드민 API")
@RestController
@RequestMapping("/v1/projects/deletion-requests")
class ProjectDeletionRequestController(
    private val queryProjectDeletionRequestService: QueryProjectDeletionRequestService,
    private val reviewProjectDeletionRequestService: ReviewProjectDeletionRequestService,
) {
    @Operation(summary = "프로젝트 삭제 신청 목록 조회", description = "신청 상태에 따라 삭제 신청을 조회합니다.")
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "조회 성공"),
            ApiResponse(responseCode = "400", description = "잘못된 조회 조건", content = [Content()]),
        ],
    )
    @GetMapping
    fun getDeletionRequests(
        @Valid @ModelAttribute queryReq: QueryProjectEditRequestReqDto,
    ): ProjectDeletionRequestListResDto = queryProjectDeletionRequestService.execute(queryReq)

    @Operation(summary = "프로젝트 삭제 신청 상세 조회")
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "조회 성공"),
            ApiResponse(responseCode = "404", description = "삭제 신청을 찾을 수 없음", content = [Content()]),
        ],
    )
    @GetMapping("/{requestId}")
    fun getDeletionRequest(
        @Parameter(description = "삭제 신청 ID") @PathVariable requestId: Long,
    ): ProjectDeletionRequestResDto = queryProjectDeletionRequestService.executeById(requestId)

    @Operation(summary = "프로젝트 삭제 신청 승인", description = "신청을 승인하고 대상 프로젝트를 삭제합니다.")
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "승인 성공"),
            ApiResponse(responseCode = "404", description = "삭제 신청 또는 프로젝트를 찾을 수 없음", content = [Content()]),
            ApiResponse(responseCode = "409", description = "이미 처리된 신청", content = [Content()]),
        ],
    )
    @RequireMfa
    @PostMapping("/{requestId}/accept")
    fun acceptDeletionRequest(
        @Parameter(description = "삭제 신청 ID") @PathVariable requestId: Long,
    ): ProjectDeletionRequestResDto = reviewProjectDeletionRequestService.accept(requestId)

    @Operation(summary = "프로젝트 삭제 신청 거절", description = "거절 사유를 기록하고 프로젝트를 유지합니다.")
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "거절 성공"),
            ApiResponse(responseCode = "400", description = "잘못된 거절 사유", content = [Content()]),
            ApiResponse(responseCode = "404", description = "삭제 신청을 찾을 수 없음", content = [Content()]),
            ApiResponse(responseCode = "409", description = "이미 처리된 신청", content = [Content()]),
        ],
    )
    @PostMapping("/{requestId}/reject")
    fun rejectDeletionRequest(
        @Parameter(description = "삭제 신청 ID") @PathVariable requestId: Long,
        @RequestBody @Valid reqDto: RejectProjectRequestReqDto,
    ): ProjectDeletionRequestResDto = reviewProjectDeletionRequestService.reject(requestId, reqDto)
}
