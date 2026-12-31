package team.themoment.datagsm.oauth.authorization.domain.mfa.controller

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import team.themoment.datagsm.common.domain.mfa.dto.request.CreateMfaLoginChallengeReqDto
import team.themoment.datagsm.common.domain.mfa.dto.request.VerifyMfaLoginReqDto
import team.themoment.datagsm.common.domain.mfa.dto.response.MfaChallengeResDto
import team.themoment.datagsm.common.domain.mfa.dto.response.MfaLoginResDto
import team.themoment.datagsm.oauth.authorization.domain.mfa.service.CreateMfaLoginChallengeService
import team.themoment.datagsm.oauth.authorization.domain.mfa.service.VerifyMfaLoginService

@Tag(name = "MFA Login", description = "신뢰하지 않는 기기에서 로그인할 때의 추가 인증 API. access token 대신 로그인 처리 응답의 token으로 호출합니다.")
@RestController
@RequestMapping("/v1/oauth/mfa")
class MfaLoginController(
    private val createMfaLoginChallengeService: CreateMfaLoginChallengeService,
    private val verifyMfaLoginService: VerifyMfaLoginService,
) {
    @Operation(
        summary = "로그인 추가 인증 요청",
        description = "패스키가 등록된 계정은 패스키 인증 옵션을 반환하고, 없는 계정은 이메일로 인증 코드를 발송합니다. 수단은 서버가 정합니다.",
    )
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "추가 인증 요청 성공"),
            ApiResponse(responseCode = "400", description = "요청 검증 실패", content = [Content()]),
            ApiResponse(responseCode = "401", description = "만료되었거나 유효하지 않은 로그인. 처음부터 다시 로그인해야 합니다.", content = [Content()]),
            ApiResponse(responseCode = "429", description = "인증 코드 발송 횟수 초과", content = [Content()]),
        ],
    )
    @PostMapping("/challenges")
    fun createChallenge(
        @RequestBody @Valid reqDto: CreateMfaLoginChallengeReqDto,
    ): MfaChallengeResDto = createMfaLoginChallengeService.execute(reqDto)

    @Operation(
        summary = "로그인 추가 인증 검증",
        description =
            "성공하면 로그인을 마치고 redirectUrl을 반환합니다. 브라우저가 이 주소로 최상위 이동해야 SSO 쿠키가 설정됩니다. " +
                "trustDevice가 true이면 이때 신뢰 기기 쿠키도 설정되어 30일간 이 기기의 로그인에서 추가 인증을 생략합니다.",
    )
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "로그인 완료"),
            ApiResponse(responseCode = "400", description = "요청 검증 실패 / 인증 코드 불일치 / 패스키 인증 실패", content = [Content()]),
            ApiResponse(responseCode = "401", description = "만료되었거나 유효하지 않은 로그인. 처음부터 다시 로그인해야 합니다.", content = [Content()]),
            ApiResponse(responseCode = "404", description = "만료되었거나 유효하지 않은 추가 인증 요청 / 학생 또는 동아리가 없음", content = [Content()]),
            ApiResponse(responseCode = "409", description = "변경할 학번이 이미 존재함", content = [Content()]),
            ApiResponse(responseCode = "422", description = "로그인 도중 새 학생 정보 수정 요청이 생김", content = [Content()]),
            ApiResponse(responseCode = "429", description = "추가 인증 시도 또는 클라이언트 요청 횟수 초과", content = [Content()]),
        ],
    )
    @PostMapping("/verifications")
    fun verifyChallenge(
        @RequestBody @Valid reqDto: VerifyMfaLoginReqDto,
    ): MfaLoginResDto = verifyMfaLoginService.execute(reqDto)
}
