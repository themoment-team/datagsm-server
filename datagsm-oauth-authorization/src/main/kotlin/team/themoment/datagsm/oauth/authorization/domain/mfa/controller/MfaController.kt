package team.themoment.datagsm.oauth.authorization.domain.mfa.controller

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import team.themoment.datagsm.common.domain.mfa.dto.request.RegisterPasskeyReqDto
import team.themoment.datagsm.common.domain.mfa.dto.request.VerifyMfaChallengeReqDto
import team.themoment.datagsm.common.domain.mfa.dto.response.MfaChallengeResDto
import team.themoment.datagsm.common.domain.mfa.dto.response.MfaResDto
import team.themoment.datagsm.common.domain.mfa.dto.response.PasskeyResDto
import team.themoment.datagsm.oauth.authorization.domain.mfa.service.CreateMfaChallengeService
import team.themoment.datagsm.oauth.authorization.domain.mfa.service.CreatePasskeyOptionsService
import team.themoment.datagsm.oauth.authorization.domain.mfa.service.DeletePasskeyService
import team.themoment.datagsm.oauth.authorization.domain.mfa.service.DeleteTrustedDevicesService
import team.themoment.datagsm.oauth.authorization.domain.mfa.service.QueryMfaService
import team.themoment.datagsm.oauth.authorization.domain.mfa.service.RegisterPasskeyService
import team.themoment.datagsm.oauth.authorization.domain.mfa.service.VerifyMfaChallengeService
import team.themoment.datagsm.oauth.authorization.global.security.authentication.principal.OauthUserPrincipal

@Tag(name = "MFA", description = "추가 인증 관련 API. DataGSM 웹에 발급한 access token으로만 호출할 수 있습니다.")
@RestController
@RequestMapping("/v1/mfa")
class MfaController(
    private val queryMfaService: QueryMfaService,
    private val createMfaChallengeService: CreateMfaChallengeService,
    private val verifyMfaChallengeService: VerifyMfaChallengeService,
    private val createPasskeyOptionsService: CreatePasskeyOptionsService,
    private val registerPasskeyService: RegisterPasskeyService,
    private val deletePasskeyService: DeletePasskeyService,
    private val deleteTrustedDevicesService: DeleteTrustedDevicesService,
) {
    @Operation(summary = "추가 인증 정보 조회", description = "현재 적용되는 인증 수단과 등록된 패스키 목록을 조회합니다.")
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "조회 성공"),
            ApiResponse(responseCode = "401", description = "인증 실패", content = [Content()]),
            ApiResponse(responseCode = "403", description = "허용되지 않은 클라이언트의 토큰", content = [Content()]),
            ApiResponse(responseCode = "404", description = "계정을 찾을 수 없음", content = [Content()]),
        ],
    )
    @GetMapping
    fun getMfa(
        @AuthenticationPrincipal principal: OauthUserPrincipal,
    ): MfaResDto = queryMfaService.execute(principal)

    @Operation(
        summary = "추가 인증 요청",
        description = "패스키가 등록된 계정은 패스키 인증 옵션을 반환하고, 없는 계정은 이메일로 인증 코드를 발송합니다. 수단은 서버가 정합니다.",
    )
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "추가 인증 요청 성공"),
            ApiResponse(responseCode = "401", description = "인증 실패", content = [Content()]),
            ApiResponse(responseCode = "403", description = "허용되지 않은 클라이언트의 토큰", content = [Content()]),
            ApiResponse(responseCode = "404", description = "계정을 찾을 수 없음", content = [Content()]),
            ApiResponse(responseCode = "429", description = "인증 코드 발송 횟수 초과", content = [Content()]),
        ],
    )
    @PostMapping("/challenges")
    fun createChallenge(
        @AuthenticationPrincipal principal: OauthUserPrincipal,
    ): MfaChallengeResDto = createMfaChallengeService.execute(principal)

    @Operation(
        summary = "추가 인증 검증",
        description = "성공하면 요청에 쓴 access token으로 10분간 중요 작업을 할 수 있습니다. 토큰을 갱신하면 다시 인증해야 합니다.",
    )
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "204", description = "추가 인증 성공", content = [Content()]),
            ApiResponse(responseCode = "400", description = "요청 검증 실패 / 인증 코드 불일치 / 패스키 인증 실패", content = [Content()]),
            ApiResponse(responseCode = "401", description = "인증 실패", content = [Content()]),
            ApiResponse(responseCode = "403", description = "허용되지 않은 클라이언트의 토큰", content = [Content()]),
            ApiResponse(responseCode = "404", description = "만료되었거나 유효하지 않은 추가 인증 요청", content = [Content()]),
            ApiResponse(responseCode = "429", description = "요청 횟수 초과", content = [Content()]),
        ],
    )
    @PostMapping("/verifications")
    fun verifyChallenge(
        @AuthenticationPrincipal principal: OauthUserPrincipal,
        @RequestBody @Valid reqDto: VerifyMfaChallengeReqDto,
    ) {
        verifyMfaChallengeService.execute(principal, reqDto)
    }

    @Operation(summary = "패스키 등록 옵션 발급", description = "추가 인증을 마친 토큰으로 패스키 등록에 필요한 옵션을 발급받습니다.")
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "발급 성공"),
            ApiResponse(responseCode = "401", description = "인증 실패", content = [Content()]),
            ApiResponse(responseCode = "403", description = "허용되지 않은 클라이언트의 토큰", content = [Content()]),
            ApiResponse(responseCode = "404", description = "계정을 찾을 수 없음", content = [Content()]),
            ApiResponse(responseCode = "428", description = "추가 인증 필요", content = [Content()]),
        ],
    )
    @PostMapping("/passkeys/options")
    fun createPasskeyOptions(
        @AuthenticationPrincipal principal: OauthUserPrincipal,
    ): MfaChallengeResDto = createPasskeyOptionsService.execute(principal)

    @Operation(summary = "패스키 등록", description = "패스키를 등록하고 계정 이메일로 알립니다. 등록 후에는 이메일 코드 대신 패스키로만 추가 인증할 수 있습니다. 실패하면 등록 옵션을 다시 발급받아야 합니다.")
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "등록 성공"),
            ApiResponse(responseCode = "400", description = "요청 검증 실패 / 유효하지 않은 패스키", content = [Content()]),
            ApiResponse(responseCode = "401", description = "인증 실패", content = [Content()]),
            ApiResponse(responseCode = "403", description = "허용되지 않은 클라이언트의 토큰", content = [Content()]),
            ApiResponse(responseCode = "404", description = "만료되었거나 유효하지 않은 등록 요청", content = [Content()]),
        ],
    )
    @PostMapping("/passkeys")
    fun registerPasskey(
        @AuthenticationPrincipal principal: OauthUserPrincipal,
        @RequestBody @Valid reqDto: RegisterPasskeyReqDto,
    ): PasskeyResDto = registerPasskeyService.execute(principal, reqDto)

    @Operation(summary = "패스키 삭제", description = "추가 인증을 마친 토큰으로 본인의 패스키를 삭제하고 계정 이메일로 알립니다.")
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "204", description = "삭제 성공", content = [Content()]),
            ApiResponse(responseCode = "401", description = "인증 실패", content = [Content()]),
            ApiResponse(responseCode = "403", description = "허용되지 않은 클라이언트의 토큰", content = [Content()]),
            ApiResponse(responseCode = "404", description = "패스키를 찾을 수 없음", content = [Content()]),
            ApiResponse(responseCode = "428", description = "추가 인증 필요", content = [Content()]),
        ],
    )
    @DeleteMapping("/passkeys/{passkeyId}")
    fun deletePasskey(
        @AuthenticationPrincipal principal: OauthUserPrincipal,
        @PathVariable passkeyId: Long,
    ) {
        deletePasskeyService.execute(principal, passkeyId)
    }

    @Operation(summary = "신뢰 기기 전체 해제", description = "모든 기기의 신뢰를 해제해 다음 로그인부터 추가 인증을 다시 요구합니다. 이미 로그인된 세션은 유지됩니다.")
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "204", description = "해제 성공 (신뢰 기기가 없던 경우에도 동일)", content = [Content()]),
            ApiResponse(responseCode = "401", description = "인증 실패", content = [Content()]),
            ApiResponse(responseCode = "403", description = "허용되지 않은 클라이언트의 토큰", content = [Content()]),
        ],
    )
    @DeleteMapping("/trusted-devices")
    fun deleteTrustedDevices(
        @AuthenticationPrincipal principal: OauthUserPrincipal,
    ) {
        deleteTrustedDevicesService.execute(principal)
    }
}
