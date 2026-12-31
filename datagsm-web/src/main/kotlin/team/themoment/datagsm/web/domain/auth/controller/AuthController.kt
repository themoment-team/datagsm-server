package team.themoment.datagsm.web.domain.auth.controller

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.ModelAttribute
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import team.themoment.datagsm.common.domain.account.entity.constant.AccountRole
import team.themoment.datagsm.common.domain.auth.dto.request.CreateApiKeyReqDto
import team.themoment.datagsm.common.domain.auth.dto.request.ExtendApiKeyReqDto
import team.themoment.datagsm.common.domain.auth.dto.request.ModifyApiKeyReqDto
import team.themoment.datagsm.common.domain.auth.dto.request.ModifyApiKeyScopesReqDto
import team.themoment.datagsm.common.domain.auth.dto.request.SearchApiKeyReqDto
import team.themoment.datagsm.common.domain.auth.dto.response.ApiKeyResDto
import team.themoment.datagsm.common.domain.auth.dto.response.ApiKeySearchResDto
import team.themoment.datagsm.common.domain.auth.dto.response.ApiKeyUsageResDto
import team.themoment.datagsm.common.domain.auth.dto.response.ApiScopeGroupListResDto
import team.themoment.datagsm.common.domain.auth.dto.response.ApiScopeResDto
import team.themoment.datagsm.web.domain.auth.service.CreateCurrentAccountApiKeyService
import team.themoment.datagsm.web.domain.auth.service.DeleteApiKeyByIdService
import team.themoment.datagsm.web.domain.auth.service.DeleteCurrentAccountApiKeyService
import team.themoment.datagsm.web.domain.auth.service.ExtendApiKeyByIdService
import team.themoment.datagsm.web.domain.auth.service.ModifyApiKeyScopesByIdService
import team.themoment.datagsm.web.domain.auth.service.ModifyCurrentAccountApiKeyService
import team.themoment.datagsm.web.domain.auth.service.QueryApiScopeByScopeNameService
import team.themoment.datagsm.web.domain.auth.service.QueryApiScopeGroupService
import team.themoment.datagsm.web.domain.auth.service.QueryCurrentAccountApiKeyService
import team.themoment.datagsm.web.domain.auth.service.QueryCurrentAccountApiKeyUsageService
import team.themoment.datagsm.web.domain.auth.service.RotateCurrentAccountApiKeyService
import team.themoment.datagsm.web.domain.auth.service.SearchApiKeyService
import team.themoment.datagsm.web.global.security.mfa.RequireMfa
import team.themoment.sdk.response.CommonApiResponse

@Tag(name = "Auth", description = "인증 관련 API")
@RestController
@RequestMapping("/v1/auth")
class AuthController(
    private val createCurrentAccountApiKeyService: CreateCurrentAccountApiKeyService,
    private val deleteCurrentAccountApiKeyService: DeleteCurrentAccountApiKeyService,
    private val deleteApiKeyByIdService: DeleteApiKeyByIdService,
    private val extendApiKeyByIdService: ExtendApiKeyByIdService,
    private val modifyApiKeyScopesByIdService: ModifyApiKeyScopesByIdService,
    private val modifyCurrentAccountApiKeyService: ModifyCurrentAccountApiKeyService,
    private val queryCurrentAccountApiKeyService: QueryCurrentAccountApiKeyService,
    private val queryCurrentAccountApiKeyUsageService: QueryCurrentAccountApiKeyUsageService,
    private val queryApiScopeByScopeNameService: QueryApiScopeByScopeNameService,
    private val queryApiScopeGroupService: QueryApiScopeGroupService,
    private val rotateCurrentAccountApiKeyService: RotateCurrentAccountApiKeyService,
    private val searchApiKeyService: SearchApiKeyService,
) {
    @Operation(summary = "API 키 생성", description = "새로운 API 키를 생성합니다. scope를 지정하여 세부 권한을 설정할 수 있습니다.")
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "API 키 생성 성공"),
            ApiResponse(responseCode = "400", description = "요청 검증 실패 / 유효하지 않거나 허용되지 않은 scope", content = [Content()]),
            ApiResponse(responseCode = "404", description = "계정을 찾을 수 없음", content = [Content()]),
            ApiResponse(responseCode = "409", description = "이미 API 키가 존재함", content = [Content()]),
            ApiResponse(responseCode = "401", description = "인증 실패", content = [Content()]),
        ],
    )
    @RequireMfa
    @PostMapping("/api-keys/my")
    fun createApiKey(
        @RequestBody @Valid reqDto: CreateApiKeyReqDto,
    ): ApiKeyResDto = createCurrentAccountApiKeyService.execute(reqDto)

    @Operation(
        summary = "API 키 갱신",
        description =
            "기존 API 키의 만료일을 갱신합니다. 권한 범위 또는 설명이 변경되면 새 키를 발급하고 원본을 반환하며 기존 키는 무효화됩니다. 둘 다 같으면 키를 유지하고 " +
                "마스킹하여 반환합니다. 갱신 가능 기간을 지난 키는 삭제됩니다.",
    )
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "API 키 갱신 성공"),
            ApiResponse(responseCode = "400", description = "요청 검증 실패 / 유효하지 않거나 허용되지 않은 scope", content = [Content()]),
            ApiResponse(responseCode = "404", description = "API 키를 찾을 수 없음 / 계정을 찾을 수 없음", content = [Content()]),
            ApiResponse(responseCode = "410", description = "API 키 갱신 가능 기간이 지남 (키 삭제됨)", content = [Content()]),
            ApiResponse(responseCode = "401", description = "인증 실패", content = [Content()]),
        ],
    )
    @RequireMfa
    @PutMapping("/api-keys/my")
    fun modifyApiKey(
        @RequestBody @Valid reqDto: ModifyApiKeyReqDto,
    ): ApiKeyResDto = modifyCurrentAccountApiKeyService.execute(reqDto)

    @Operation(summary = "API 키 로테이션", description = "보안상의 이유로 기존 API 키를 로테이션합니다. 기존 Scope와 Description은 유지되며, UUID만 새로 발급됩니다.")
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "API 키 로테이션 성공"),
            ApiResponse(responseCode = "404", description = "API 키를 찾을 수 없음 / 계정을 찾을 수 없음", content = [Content()]),
            ApiResponse(responseCode = "410", description = "API 키 갱신 기간이 지남 (키 삭제됨)", content = [Content()]),
            ApiResponse(responseCode = "401", description = "인증 실패", content = [Content()]),
        ],
    )
    @RequireMfa
    @PostMapping("/api-keys/my/rotations")
    fun rotateApiKey(): ApiKeyResDto = rotateCurrentAccountApiKeyService.execute()

    @Operation(summary = "API 키 삭제", description = "현재 인증된 사용자의 API 키를 삭제합니다.")
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "API 키 삭제 성공"),
            ApiResponse(responseCode = "404", description = "계정을 찾을 수 없음", content = [Content()]),
            ApiResponse(responseCode = "401", description = "인증 실패", content = [Content()]),
        ],
    )
    @RequireMfa
    @DeleteMapping("/api-keys/my")
    fun deleteApiKey(): CommonApiResponse<Nothing> {
        deleteCurrentAccountApiKeyService.execute()
        return CommonApiResponse.success("API 키가 삭제되었습니다.")
    }

    @Operation(summary = "ID로 API 키 삭제", description = "특정 ID를 가진 API 키를 삭제합니다. 관리자 전용 API입니다. (ADMIN, ROOT 권한 필요)")
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "API 키 삭제 성공"),
            ApiResponse(responseCode = "404", description = "API 키를 찾을 수 없음", content = [Content()]),
            ApiResponse(responseCode = "403", description = "관리자 권한 없음", content = [Content()]),
            ApiResponse(responseCode = "401", description = "인증 실패", content = [Content()]),
        ],
    )
    @RequireMfa
    @DeleteMapping("/api-keys/{apiKeyId}")
    fun deleteApiKeyById(
        @Parameter(description = "삭제할 API 키 ID", required = true)
        @PathVariable
        apiKeyId: Long,
    ): CommonApiResponse<Nothing> {
        deleteApiKeyByIdService.execute(apiKeyId)
        return CommonApiResponse.success("API 키가 삭제되었습니다.")
    }

    @Operation(summary = "ID로 API 키 만료일 연장", description = "특정 ID를 가진 API 키의 만료일을 연장합니다. 관리자 전용 API입니다. (ADMIN, ROOT 권한 필요)")
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "API 키 연장 성공"),
            ApiResponse(responseCode = "400", description = "연장 일수는 1~365일이어야 함 / 요청 검증 실패", content = [Content()]),
            ApiResponse(responseCode = "404", description = "API 키를 찾을 수 없음", content = [Content()]),
            ApiResponse(responseCode = "410", description = "API 키 갱신 기간이 지남 (키 삭제됨)", content = [Content()]),
            ApiResponse(responseCode = "403", description = "관리자 권한 없음", content = [Content()]),
            ApiResponse(responseCode = "401", description = "인증 실패", content = [Content()]),
        ],
    )
    @RequireMfa
    @PatchMapping("/api-keys/{apiKeyId}/expiration")
    fun extendApiKeyById(
        @Parameter(description = "연장할 API 키 ID", required = true)
        @PathVariable
        apiKeyId: Long,
        @RequestBody @Valid reqDto: ExtendApiKeyReqDto,
    ): ApiKeyResDto = extendApiKeyByIdService.execute(apiKeyId, reqDto)

    @Operation(
        summary = "ID로 API 키 권한 범위 수정",
        description =
            "특정 ID를 가진 API 키의 권한 범위를 수정합니다. 키 값과 만료일은 유지되며 API 키는 마스킹되어 반환됩니다. " +
                "키를 발급한 계정의 역할에 허용된 범위만 지정할 수 있습니다. 관리자 전용 API입니다. (ADMIN, ROOT 권한 필요)",
    )
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "API 키 권한 범위 수정 성공"),
            ApiResponse(responseCode = "400", description = "요청 검증 실패 / 키를 발급한 계정에 허용되지 않는 scope", content = [Content()]),
            ApiResponse(responseCode = "404", description = "API 키를 찾을 수 없음 / 계정을 찾을 수 없음", content = [Content()]),
            ApiResponse(responseCode = "403", description = "관리자 권한 없음", content = [Content()]),
            ApiResponse(responseCode = "401", description = "인증 실패", content = [Content()]),
        ],
    )
    @RequireMfa
    @PatchMapping("/api-keys/{apiKeyId}/scopes")
    fun modifyApiKeyScopesById(
        @Parameter(description = "권한 범위를 수정할 API 키 ID", required = true)
        @PathVariable
        apiKeyId: Long,
        @RequestBody @Valid reqDto: ModifyApiKeyScopesReqDto,
    ): ApiKeyResDto = modifyApiKeyScopesByIdService.execute(apiKeyId, reqDto)

    @Operation(summary = "API 키 조회", description = "현재 로그인한 사용자의 API 키를 조회합니다. API 키는 마스킹되어 반환됩니다.")
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "API 키 조회 성공"),
            ApiResponse(responseCode = "404", description = "API 키를 찾을 수 없음 / 계정을 찾을 수 없음", content = [Content()]),
            ApiResponse(responseCode = "401", description = "인증 실패", content = [Content()]),
        ],
    )
    @GetMapping("/api-keys/my")
    fun getApiKey(): ApiKeyResDto = queryCurrentAccountApiKeyService.execute()

    @Operation(summary = "내 API 키 사용량 조회", description = "현재 분을 제외한 OpenAPI 요청 수와 오류율, 토큰 버킷의 최고 소진율을 조회합니다.")
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "사용량 조회 성공"),
            ApiResponse(responseCode = "400", description = "지원하지 않는 기간", content = [Content()]),
            ApiResponse(responseCode = "401", description = "인증 실패", content = [Content()]),
            ApiResponse(responseCode = "404", description = "API 키를 찾을 수 없음", content = [Content()]),
            ApiResponse(responseCode = "503", description = "사용량 조회 실패", content = [Content()]),
        ],
    )
    @GetMapping("/api-keys/my/usage")
    fun getApiKeyUsage(
        @Parameter(description = "조회 기간", schema = Schema(allowableValues = ["24h", "7d", "30d"], defaultValue = "24h"))
        @RequestParam(required = false)
        period: String?,
    ): ApiKeyUsageResDto = queryCurrentAccountApiKeyUsageService.execute(period ?: "24h")

    @Operation(summary = "API 키 검색", description = "필터 조건에 맞는 API 키를 검색합니다. API 키는 마스킹되어 반환되며, 발급한 계정의 ID와 이메일이 포함됩니다. (ADMIN, ROOT 권한 필요)")
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "검색 성공"),
            ApiResponse(responseCode = "400", description = "잘못된 요청 (검증 실패)", content = [Content()]),
            ApiResponse(responseCode = "403", description = "관리자 권한 없음", content = [Content()]),
            ApiResponse(responseCode = "401", description = "인증 실패", content = [Content()]),
        ],
    )
    @GetMapping("/api-keys")
    fun searchApiKeys(
        @Valid @ModelAttribute searchReq: SearchApiKeyReqDto,
    ): ApiKeySearchResDto = searchApiKeyService.execute(searchReq)

    @Operation(summary = "역할별 사용 가능한 API 권한 범위 조회", description = "역할별 사용 가능한 API 권한 범위를 카테고리별로 조회합니다. ROOT를 지정하면 빈 목록을 반환합니다.")
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "조회 성공"),
            ApiResponse(responseCode = "400", description = "유효하지 않은 역할 값", content = [Content()]),
            ApiResponse(responseCode = "401", description = "인증 실패", content = [Content()]),
        ],
    )
    @GetMapping("/api-keys/available-scopes")
    fun getApiScopes(
        @Parameter(description = "계정 역할 (USER, ADMIN, ROOT; ROOT는 빈 목록 반환)", required = true)
        @RequestParam
        role: AccountRole,
    ): ApiScopeGroupListResDto = queryApiScopeGroupService.execute(role)

    @Operation(summary = "API 권한 범위 단건 조회", description = "특정 API 권한 범위의 상세 정보를 조회합니다.")
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "조회 성공"),
            ApiResponse(responseCode = "404", description = "존재하지 않는 권한 범위", content = [Content()]),
            ApiResponse(responseCode = "401", description = "인증 실패", content = [Content()]),
        ],
    )
    @GetMapping("/api-keys/scopes/{scopeName}")
    fun getApiScope(
        @Parameter(description = "조회할 권한 범위 이름", example = "student:read", required = true)
        @PathVariable
        scopeName: String,
    ): ApiScopeResDto = queryApiScopeByScopeNameService.execute(scopeName)
}
