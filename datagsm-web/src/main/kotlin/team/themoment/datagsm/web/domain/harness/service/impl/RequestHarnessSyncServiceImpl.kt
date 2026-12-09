package team.themoment.datagsm.web.domain.harness.service.impl

import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import team.themoment.datagsm.common.domain.harness.constant.HarnessSyncRunState
import team.themoment.datagsm.common.domain.harness.dto.response.HarnessSyncRunResDto
import team.themoment.datagsm.web.domain.harness.service.RequestHarnessSyncService
import team.themoment.datagsm.web.domain.harness.support.HarnessGithubAccessor
import team.themoment.datagsm.web.domain.harness.support.HarnessSyncWorkflowAccessor
import team.themoment.datagsm.web.domain.harness.util.HarnessSelectionResolver
import team.themoment.datagsm.web.global.thirdparty.github.GithubApiClient
import team.themoment.sdk.exception.ExpectedException
import java.time.Clock

/**
 * "지금 동기화". 원본 레포의 동기화 워크플로를 이 레포만 대상으로 실행한다.
 * 엔진이 건너뛰는 경우(동기화 꺼짐, 동기화할 항목 없음, 열린 동기화 PR)와 이미 진행 중인 실행이 있는 경우는 요청을 받지 않는다.
 */
@Service
class RequestHarnessSyncServiceImpl(
    private val harnessGithubAccessor: HarnessGithubAccessor,
    private val harnessSyncWorkflowAccessor: HarnessSyncWorkflowAccessor,
    private val githubApiClient: GithubApiClient,
    private val clock: Clock = Clock.systemUTC(),
) : RequestHarnessSyncService {
    override fun execute(
        owner: String,
        repo: String,
    ): HarnessSyncRunResDto {
        val context = harnessGithubAccessor.loadContext(owner, repo)
        val repository = context.repository
        if (!context.config.enabled) {
            throw ExpectedException("동기화가 꺼져 있는 레포지토리입니다.", HttpStatus.CONFLICT)
        }

        // 엔진은 받을 항목이 없는 레포를 건너뛴다(skipped_no_files). 실행해도 PR 없이 성공으로 끝나므로 막는다
        if (HarnessSelectionResolver.resolveSelectedItemIds(context.manifest, context.config).isEmpty()) {
            throw ExpectedException("동기화할 항목이 없는 레포지토리입니다.", HttpStatus.CONFLICT)
        }

        // 엔진(list-installed-repos.py의 has_open_sync_pr)과 같이 동기화 브랜치 이름 전체로 찾는다
        if (githubApiClient.hasOpenPullRequest(context.installationToken, repository.owner, repository.repo, context.syncBranch)) {
            throw ExpectedException("이미 열려 있는 동기화 PR이 있습니다.", HttpStatus.CONFLICT)
        }

        // 확인과 실행 사이에 잠금이 없어 거의 동시에 들어온 요청은 둘 다 실행될 수 있다. 워크플로가 레포별로 차례로 실행하므로 막지 않는다
        if (harnessSyncWorkflowAccessor.findLatestRun(repository)?.status?.let { it != "completed" } == true) {
            throw ExpectedException("이미 진행 중인 동기화가 있습니다.", HttpStatus.CONFLICT)
        }

        val url = harnessSyncWorkflowAccessor.dispatch(repository)
        return HarnessSyncRunResDto(requestedAt = clock.instant(), state = HarnessSyncRunState.IN_PROGRESS, url = url)
    }
}
