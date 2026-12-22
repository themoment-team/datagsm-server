package team.themoment.datagsm.web.domain.harness.service.impl

import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import team.themoment.datagsm.common.domain.harness.dto.response.HarnessSyncTargetListResDto
import team.themoment.datagsm.common.domain.project.repository.ProjectJpaRepository
import team.themoment.datagsm.web.domain.harness.service.QueryHarnessSyncTargetService
import team.themoment.datagsm.web.domain.harness.util.GithubRepositoryUrlParser
import team.themoment.datagsm.web.global.data.HarnessEnvironment
import team.themoment.sdk.exception.ExpectedException
import team.themoment.sdk.logging.logger.logger
import java.security.MessageDigest

/**
 * 동기화 워크플로가 PR을 보낼 수 있는 레포 목록. GitHub App만 설치하고 DataGSM 프로젝트에 등록하지 않은 레포는 동기화하지 않는다.
 * 웹 하네스 화면과 같은 URL 규칙으로 해석하고, 프로젝트 상태(운영 중·종료)는 가리지 않는다.
 */
@Service
class QueryHarnessSyncTargetServiceImpl(
    private val harnessEnvironment: HarnessEnvironment,
    private val projectJpaRepository: ProjectJpaRepository,
) : QueryHarnessSyncTargetService {
    @Transactional(readOnly = true)
    override fun execute(token: String?): HarnessSyncTargetListResDto {
        verifyToken(token)
        val repositories =
            GithubRepositoryUrlParser
                .parseAll(projectJpaRepository.findAllRepositoryUrls())
                .map { it.normalizedFullName }
                .sorted()
        return HarnessSyncTargetListResDto(totalElements = repositories.size, repositories = repositories)
    }

    private fun verifyToken(token: String?) {
        val expected = harnessEnvironment.syncTargets.token
        if (expected.isBlank()) {
            logger().error("Rejected harness sync target request because sync targets token is not configured")
            throw ExpectedException("AI 하네스 동기화 토큰이 설정되지 않았습니다.", HttpStatus.SERVICE_UNAVAILABLE)
        }
        val matches =
            token != null &&
                MessageDigest.isEqual(token.toByteArray(Charsets.UTF_8), expected.toByteArray(Charsets.UTF_8))
        if (!matches) {
            throw ExpectedException("유효하지 않은 동기화 토큰입니다.", HttpStatus.UNAUTHORIZED)
        }
    }
}
