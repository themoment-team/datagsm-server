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

        val repositoryProjects =
            projects.sortedBy { it.id }.mapNotNull { project ->
                project.id?.let { HarnessProjectResDto(id = it, name = project.name) to project.repositories }
            }

        val projectsByRepository = linkedMapOf<String, Pair<GithubRepositoryRef, MutableList<HarnessProjectResDto>>>()
        repositoryProjects.forEach { (repositoryProject, urls) ->
            GithubRepositoryUrlParser.parseAll(urls).forEach { repository ->
                projectsByRepository
                    .getOrPut(repository.normalizedFullName) { repository to mutableListOf() }
                    .second += repositoryProject
            }
        }

        // 지원하는 레포에 하위 경로를 붙인 주소(`.../tree/main`)는 같은 레포가 두 줄로 나오지 않도록 그 레포에 합친다
        val projectsByUnsupportedUrl = linkedMapOf<String, Pair<String, MutableList<HarnessProjectResDto>>>()
        repositoryProjects.forEach { (repositoryProject, urls) ->
            urls
                .map { it.trim() }
                .filter { it.isNotEmpty() && GithubRepositoryUrlParser.parse(it) == null }
                .distinctBy { it.lowercase() }
                .forEach { url ->
                    val covered =
                        GithubRepositoryUrlParser
                            .parseRepositoryPrefix(url)
                            ?.let { projectsByRepository[it.normalizedFullName] }
                    when {
                        covered != null -> if (repositoryProject !in covered.second) covered.second += repositoryProject
                        GithubRepositoryUrlParser.isHttpUrl(url) ->
                            projectsByUnsupportedUrl.getOrPut(url.lowercase()) { url to mutableListOf() }.second += repositoryProject
                    }
                }
        }
        return MyHarnessRepositories(
            github =
                projectsByRepository.values
                    .map { (repository, projects) -> MyHarnessRepository(repository, projects.sortedBy { it.id }) }
                    .sortedBy { it.repository.normalizedFullName },
            unsupported =
                projectsByUnsupportedUrl.values
                    .map { (url, projects) -> MyUnsupportedRepository(url, projects) }
                    .sortedBy { it.url.lowercase() },
        )
    }
}
