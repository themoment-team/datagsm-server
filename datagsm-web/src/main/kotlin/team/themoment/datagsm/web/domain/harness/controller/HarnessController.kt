package team.themoment.datagsm.web.domain.harness.controller

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import team.themoment.datagsm.common.domain.harness.dto.request.CreateHarnessConfigPullRequestReqDto
import team.themoment.datagsm.common.domain.harness.dto.request.PreviewHarnessConfigReqDto
import team.themoment.datagsm.common.domain.harness.dto.response.HarnessBranchListResDto
import team.themoment.datagsm.common.domain.harness.dto.response.HarnessConfigPreviewResDto
import team.themoment.datagsm.common.domain.harness.dto.response.HarnessInstallUrlResDto
import team.themoment.datagsm.common.domain.harness.dto.response.HarnessPullRequestResDto
import team.themoment.datagsm.common.domain.harness.dto.response.HarnessRepositoryDetailResDto
import team.themoment.datagsm.common.domain.harness.dto.response.HarnessRepositoryListResDto
import team.themoment.datagsm.common.domain.harness.dto.response.HarnessSyncRunResDto
import team.themoment.datagsm.web.domain.harness.service.CreateHarnessConfigPullRequestService
import team.themoment.datagsm.web.domain.harness.service.PreviewHarnessConfigService
import team.themoment.datagsm.web.domain.harness.service.QueryHarnessBranchService
import team.themoment.datagsm.web.domain.harness.service.QueryHarnessInstallUrlService
import team.themoment.datagsm.web.domain.harness.service.QueryHarnessRepositoryDetailService
import team.themoment.datagsm.web.domain.harness.service.QueryHarnessRepositoryService
import team.themoment.datagsm.web.domain.harness.service.RequestHarnessSyncService

@Tag(
    name = "AI Harness",
    description = "내 프로젝트에 등록된 GitHub 레포지토리의 AI 하네스 동기화 설치·설정 API. 프로젝트 신청자 또는 참여자만 사용할 수 있다",
)
@RestController
@RequestMapping("/v1/harness/repositories")
class HarnessController(
    private val queryHarnessRepositoryService: QueryHarnessRepositoryService,
    private val queryHarnessInstallUrlService: QueryHarnessInstallUrlService,
    private val queryHarnessRepositoryDetailService: QueryHarnessRepositoryDetailService,
    private val queryHarnessBranchService: QueryHarnessBranchService,
    private val previewHarnessConfigService: PreviewHarnessConfigService,
    private val createHarnessConfigPullRequestService: CreateHarnessConfigPullRequestService,
    private val requestHarnessSyncService: RequestHarnessSyncService,
) {
    @Operation(
        summary = "내 프로젝트 레포지토리 목록 조회",
        description =
            "내가 신청했거나 참여한 프로젝트에 등록된 레포지토리와 AI 하네스 설치·동기화 활성화 여부를 조회합니다. " +
                "github.com/<owner>/<repo> 형식이 아닌 http(s) 주소(GitLab 등)도 supported=false로 목록 뒤쪽에 포함합니다.",
    )
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "조회 성공"),
            ApiResponse(responseCode = "401", description = "로그인 인증 정보가 없거나 유효하지 않음", content = [Content()]),
            ApiResponse(responseCode = "403", description = "학생 정보가 연결되지 않은 계정", content = [Content()]),
            ApiResponse(responseCode = "502", description = "GitHub 요청 실패", content = [Content()]),
            ApiResponse(responseCode = "503", description = "AI 하네스 GitHub App이 설정되지 않음", content = [Content()]),
        ],
    )
    @GetMapping
    fun getRepositories(): HarnessRepositoryListResDto = queryHarnessRepositoryService.execute()

    @Operation(
        summary = "AI 하네스 상세 조회",
        description = "설치된 레포지토리의 동기화 설정, 동기화 항목과 선택 상태, 열린 설정 PR, 최근 동기화 PR을 조회합니다. 설정은 레포지토리 기본 브랜치의 .harness/sync.yml을 기준으로 합니다.",
    )
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "조회 성공"),
            ApiResponse(responseCode = "403", description = "내 프로젝트에 등록된 레포지토리가 아님", content = [Content()]),
            ApiResponse(responseCode = "404", description = "AI 하네스가 설치되지 않은 레포지토리", content = [Content()]),
            ApiResponse(responseCode = "422", description = "레포지토리의 .harness/sync.yml 형식이 올바르지 않음", content = [Content()]),
            ApiResponse(responseCode = "502", description = "GitHub 요청 실패", content = [Content()]),
            ApiResponse(responseCode = "503", description = "AI 하네스 GitHub App 또는 원본을 사용할 수 없음", content = [Content()]),
        ],
    )
    @GetMapping("/{owner}/{repo}")
    fun getRepository(
        @Parameter(description = "레포지토리 소유자") @PathVariable owner: String,
        @Parameter(description = "레포지토리 이름") @PathVariable repo: String,
    ): HarnessRepositoryDetailResDto = queryHarnessRepositoryDetailService.execute(owner, repo)

    @Operation(
        summary = "AI 하네스 설치 주소 조회",
        description = "GitHub App 설치 화면 주소를 발급합니다. 설치할 레포지토리는 GitHub 화면에서 직접 선택하며, 설치 후 목록이나 상세를 다시 조회하면 설치 여부가 반영됩니다.",
    )
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "발급 성공"),
            ApiResponse(responseCode = "403", description = "내 프로젝트에 등록된 레포지토리가 아님", content = [Content()]),
            ApiResponse(responseCode = "502", description = "GitHub 요청 실패", content = [Content()]),
            ApiResponse(responseCode = "503", description = "AI 하네스 GitHub App이 설정되지 않음", content = [Content()]),
        ],
    )
    @GetMapping("/{owner}/{repo}/install-url")
    fun getInstallUrl(
        @Parameter(description = "레포지토리 소유자") @PathVariable owner: String,
        @Parameter(description = "레포지토리 이름") @PathVariable repo: String,
    ): HarnessInstallUrlResDto = queryHarnessInstallUrlService.execute(owner, repo)

    @Operation(summary = "브랜치 목록 조회", description = "설정 PR의 대상 브랜치로 고를 수 있는 브랜치를 조회합니다.")
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "조회 성공"),
            ApiResponse(responseCode = "403", description = "내 프로젝트에 등록된 레포지토리가 아님", content = [Content()]),
            ApiResponse(responseCode = "404", description = "AI 하네스가 설치되지 않은 레포지토리", content = [Content()]),
            ApiResponse(responseCode = "502", description = "GitHub 요청 실패", content = [Content()]),
        ],
    )
    @GetMapping("/{owner}/{repo}/branches")
    fun getBranches(
        @Parameter(description = "레포지토리 소유자") @PathVariable owner: String,
        @Parameter(description = "레포지토리 이름") @PathVariable repo: String,
    ): HarnessBranchListResDto = queryHarnessBranchService.execute(owner, repo)

    @Operation(
        summary = "동기화 설정 미리보기",
        description = "선택한 항목과 활성화 여부로 만들어질 .harness/sync.yml 내용과 추가·제거되는 항목을 계산합니다. 레포지토리에는 아무것도 쓰지 않습니다.",
    )
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "계산 성공"),
            ApiResponse(responseCode = "400", description = "검증 실패 또는 선택할 수 없는 항목·그룹 포함", content = [Content()]),
            ApiResponse(responseCode = "403", description = "내 프로젝트에 등록된 레포지토리가 아님", content = [Content()]),
            ApiResponse(responseCode = "404", description = "AI 하네스가 설치되지 않은 레포지토리", content = [Content()]),
            ApiResponse(responseCode = "422", description = "레포지토리의 .harness/sync.yml 형식이 올바르지 않음", content = [Content()]),
        ],
    )
    @PostMapping("/{owner}/{repo}/config/preview")
    fun previewConfig(
        @Parameter(description = "레포지토리 소유자") @PathVariable owner: String,
        @Parameter(description = "레포지토리 이름") @PathVariable repo: String,
        @RequestBody @Valid reqDto: PreviewHarnessConfigReqDto,
    ): HarnessConfigPreviewResDto = previewHarnessConfigService.execute(owner, repo, reqDto)

    @Operation(
        summary = "동기화 설정 PR 생성",
        description =
            "미리보기와 같은 내용으로 .harness/sync.yml을 바꾸는 PR을 대상 브랜치에 만듭니다. 동기화 끄기·켜기도 enabled 값으로 처리합니다. " +
                "동기화는 기본 브랜치의 설정을 읽으므로, 다른 브랜치로 보낸 PR은 기본 브랜치에 반영된 뒤부터 적용됩니다.",
    )
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "PR 생성 성공"),
            ApiResponse(
                responseCode = "400",
                description = "검증 실패, 선택할 수 없는 항목·그룹 포함, 변경 사항 없음 또는 대상 브랜치 없음",
                content = [Content()],
            ),
            ApiResponse(responseCode = "403", description = "내 프로젝트에 등록된 레포지토리가 아님", content = [Content()]),
            ApiResponse(responseCode = "404", description = "AI 하네스가 설치되지 않은 레포지토리", content = [Content()]),
            ApiResponse(
                responseCode = "409",
                description = "이미 열린 설정 PR이 있거나 커밋이 없는 레포지토리. 거의 동시에 들어온 두 요청은 둘 다 통과해 PR이 두 개 열릴 수 있음",
                content = [Content()],
            ),
            ApiResponse(responseCode = "422", description = "레포지토리의 .harness/sync.yml 형식이 올바르지 않음", content = [Content()]),
            ApiResponse(responseCode = "502", description = "GitHub 요청 실패", content = [Content()]),
        ],
    )
    @PostMapping("/{owner}/{repo}/config/pull-requests")
    fun createConfigPullRequest(
        @Parameter(description = "레포지토리 소유자") @PathVariable owner: String,
        @Parameter(description = "레포지토리 이름") @PathVariable repo: String,
        @RequestBody @Valid reqDto: CreateHarnessConfigPullRequestReqDto,
    ): HarnessPullRequestResDto = createHarnessConfigPullRequestService.execute(owner, repo, reqDto)

    @Operation(
        summary = "지금 동기화",
        description =
            "이 레포지토리만 대상으로 동기화를 바로 실행합니다. 결과는 기존 동기화와 같이 동기화 PR로 열리며, " +
                "실행 상태와 GitHub Actions 주소는 응답과 상세 조회의 latestSyncRun으로 확인합니다.",
    )
    @ApiResponses(
        value = [
            ApiResponse(responseCode = "200", description = "실행 요청 성공"),
            ApiResponse(responseCode = "403", description = "내 프로젝트에 등록된 레포지토리가 아님", content = [Content()]),
            ApiResponse(responseCode = "404", description = "AI 하네스가 설치되지 않은 레포지토리", content = [Content()]),
            ApiResponse(
                responseCode = "409",
                description =
                    "동기화가 꺼져 있거나, 동기화할 항목이 없거나, 열린 동기화 PR이 있거나, 이 레포의 동기화가 이미 진행 중임. " +
                        "거의 동시에 들어온 두 요청은 둘 다 실행될 수 있음",
                content = [Content()],
            ),
            ApiResponse(responseCode = "422", description = "레포지토리의 .harness/sync.yml 형식이 올바르지 않음", content = [Content()]),
            ApiResponse(responseCode = "502", description = "GitHub 요청 실패", content = [Content()]),
            ApiResponse(responseCode = "503", description = "지금 동기화 토큰 또는 AI 하네스 원본을 사용할 수 없음", content = [Content()]),
        ],
    )
    @PostMapping("/{owner}/{repo}/sync")
    fun requestSync(
        @Parameter(description = "레포지토리 소유자") @PathVariable owner: String,
        @Parameter(description = "레포지토리 이름") @PathVariable repo: String,
    ): HarnessSyncRunResDto = requestHarnessSyncService.execute(owner, repo)
}
