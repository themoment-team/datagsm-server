package team.themoment.datagsm.web.domain.harness.support

import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import team.themoment.datagsm.common.domain.harness.dto.response.HarnessProjectResDto
import team.themoment.datagsm.common.domain.project.repository.ProjectJpaRepository
import team.themoment.datagsm.web.domain.harness.dto.internal.GithubRepositoryRef
import team.themoment.datagsm.web.domain.harness.dto.internal.MyHarnessRepositories
import team.themoment.datagsm.web.domain.harness.dto.internal.MyHarnessRepository
import team.themoment.datagsm.web.domain.harness.dto.internal.MyUnsupportedRepository
import team.themoment.datagsm.web.domain.harness.util.GithubRepositoryUrlParser
import team.themoment.datagsm.web.global.security.provider.CurrentUserProvider
import team.themoment.sdk.exception.ExpectedException

/**
 * 하네스 API의 권한은 프로젝트 구성원 여부로만 판단한다. 학생이 프로젝트 신청자이거나 참여자이면
 * 그 프로젝트에 등록된 GitHub 레포를 관리할 수 있다. GitHub 쪽 권한은 따로 확인하지 않는다.
 */
@Component
class HarnessRepositoryResolver(
    private val projectJpaRepository: ProjectJpaRepository,
    private val currentUserProvider: CurrentUserProvider,
) {
    @Transactional(readOnly = true)
    fun findMyRepositories(): MyHarnessRepositories = loadMyRepositories()

    @Transactional(readOnly = true)
    fun requireMyRepository(
        owner: String,
        repo: String,
    ): GithubRepositoryRef {
        val requested = GithubRepositoryRef(owner, repo).normalizedFullName
        return loadMyRepositories().github.firstOrNull { it.repository.normalizedFullName == requested }?.repository
            ?: throw ExpectedException("내 프로젝트에 등록된 레포지토리가 아닙니다.", HttpStatus.FORBIDDEN)
    }

    private fun loadMyRepositories(): MyHarnessRepositories {
        val studentId =
            currentUserProvider.getCurrentStudent().id
                ?: throw ExpectedException("학생 정보가 연결되지 않은 계정입니다.", HttpStatus.FORBIDDEN)
        val projects = projectJpaRepository.findAllByParticipantOrApplicant(studentId)

        val projectsByRepository = linkedMapOf<String, Pair<GithubRepositoryRef, MutableList<HarnessProjectResDto>>>()
        val projectsByUnsupportedUrl = linkedMapOf<String, Pair<String, MutableList<HarnessProjectResDto>>>()
        projects.sortedBy { it.id }.forEach { project ->
            val projectId = project.id ?: return@forEach
            val repositoryProject = HarnessProjectResDto(id = projectId, name = project.name)
            GithubRepositoryUrlParser.parseAll(project.repositories).forEach { repository ->
                projectsByRepository
                    .getOrPut(repository.normalizedFullName) { repository to mutableListOf() }
                    .second += repositoryProject
            }
            project.repositories
                .map { it.trim() }
                .filter { it.isNotEmpty() && GithubRepositoryUrlParser.parse(it) == null }
                .distinctBy { it.lowercase() }
                .forEach { url ->
                    projectsByUnsupportedUrl.getOrPut(url.lowercase()) { url to mutableListOf() }.second += repositoryProject
                }
        }
        return MyHarnessRepositories(
            github =
                projectsByRepository.values
                    .map { (repository, repositoryProjects) -> MyHarnessRepository(repository, repositoryProjects) }
                    .sortedBy { it.repository.normalizedFullName },
            unsupported =
                projectsByUnsupportedUrl.values
                    .map { (url, repositoryProjects) -> MyUnsupportedRepository(url, repositoryProjects) }
                    .sortedBy { it.url.lowercase() },
        )
    }
}
