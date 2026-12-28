package team.themoment.datagsm.web.domain.student.controller

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.web.bind.WebDataBinder
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.InitBinder
import org.springframework.web.bind.annotation.ModelAttribute
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import team.themoment.datagsm.common.domain.student.dto.request.ApplyStudentEditReqDto
import team.themoment.datagsm.common.domain.student.dto.request.QueryStudentEditRequestReqDto
import team.themoment.datagsm.common.domain.student.dto.request.RejectStudentEditReqDto
import team.themoment.datagsm.common.domain.student.dto.response.ApplyStudentEditResDto
import team.themoment.datagsm.common.domain.student.dto.response.StudentEditRequestListResDto
import team.themoment.datagsm.common.domain.student.dto.response.StudentEditRequestResDto
import team.themoment.datagsm.common.domain.student.dto.response.StudentResDto
import team.themoment.datagsm.common.domain.student.entity.constant.StudentEditStatus
import team.themoment.datagsm.web.domain.student.service.AcceptStudentEditRequestService
import team.themoment.datagsm.web.domain.student.service.ApplyStudentEditRequestService
import team.themoment.datagsm.web.domain.student.service.QueryStudentEditRequestService
import team.themoment.datagsm.web.domain.student.service.RejectStudentEditRequestService
import tools.jackson.databind.JsonNode
import java.beans.PropertyEditorSupport
import io.swagger.v3.oas.annotations.parameters.RequestBody as ApiRequestBody

@Tag(name = "Student Edit Request", description = "학생 본인 정보 변경 신청 및 관리자 심사")
@RestController
@RequestMapping("/v1/students")
class StudentEditRequestController(
    private val applyService: ApplyStudentEditRequestService,
    private val queryService: QueryStudentEditRequestService,
    private val acceptService: AcceptStudentEditRequestService,
    private val rejectService: RejectStudentEditRequestService,
) {
    @InitBinder
    fun bindRequestStatus(binder: WebDataBinder) {
        binder.registerCustomEditor(
            StudentEditStatus::class.java,
            object : PropertyEditorSupport() {
                override fun setAsText(text: String) {
                    value = if (text == "ALL") null else StudentEditStatus.valueOf(text)
                }
            },
        )
    }

    @Operation(
        summary = "내 정보 변경 신청",
        description = "호실과 동아리 변경을 신청합니다. 동아리 ID를 null로 보내면 소속 해제를 신청합니다.",
        requestBody =
            ApiRequestBody(
                required = true,
                content = [Content(schema = Schema(implementation = ApplyStudentEditReqDto::class))],
            ),
    )
    @PostMapping("/me/requests")
    fun apply(
        @RequestBody reqDto: JsonNode,
    ): ApplyStudentEditResDto = applyService.execute(reqDto)

    @Operation(summary = "학생 정보 변경 신청 목록 조회", description = "관리자가 이름·학번, 상태, 변경 항목으로 신청을 검색합니다.")
    @GetMapping("/requests")
    fun search(
        @Valid @ModelAttribute queryReq: QueryStudentEditRequestReqDto,
        @RequestParam(name = "requestStatus", required = false) rawStatus: String?,
    ): StudentEditRequestListResDto {
        // ALL은 null로 변환되므로 파라미터가 생략된 경우에만 대기 상태를 기본값으로 적용한다.
        val criteria = if (rawStatus == null) queryReq.copy(requestStatus = StudentEditStatus.PENDING) else queryReq
        return queryService.execute(criteria)
    }

    @Operation(summary = "학생 정보 변경 신청 상세 조회")
    @GetMapping("/requests/{requestId}")
    fun get(
        @PathVariable requestId: Long,
    ): StudentEditRequestResDto = queryService.executeById(requestId)

    @Operation(summary = "학생 정보 변경 신청 승인")
    @PostMapping("/requests/{requestId}/accept")
    fun accept(
        @PathVariable requestId: Long,
    ): StudentResDto = acceptService.execute(requestId)

    @Operation(summary = "학생 정보 변경 신청 거절")
    @PostMapping("/requests/{requestId}/reject")
    fun reject(
        @PathVariable requestId: Long,
        @Valid @RequestBody reqDto: RejectStudentEditReqDto,
    ) = rejectService.execute(requestId, reqDto)
}
