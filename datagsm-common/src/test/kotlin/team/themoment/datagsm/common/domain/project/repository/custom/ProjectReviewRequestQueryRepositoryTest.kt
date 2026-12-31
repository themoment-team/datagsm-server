package team.themoment.datagsm.common.domain.project.repository.custom

import io.kotest.core.annotation.EnabledIf
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import org.flywaydb.core.Flyway
import org.hibernate.SessionFactory
import org.springframework.data.domain.Page
import org.springframework.data.domain.PageRequest
import org.testcontainers.containers.GenericContainer
import team.themoment.datagsm.common.domain.club.entity.ClubJpaEntity
import team.themoment.datagsm.common.domain.club.entity.constant.ClubStatus
import team.themoment.datagsm.common.domain.club.entity.constant.ClubType
import team.themoment.datagsm.common.domain.project.dto.internal.ProjectReviewRequestSummaryDto
import team.themoment.datagsm.common.domain.project.entity.ProjectDeletionRequestJpaEntity
import team.themoment.datagsm.common.domain.project.entity.ProjectEditRequestJpaEntity
import team.themoment.datagsm.common.domain.project.entity.ProjectJpaEntity
import team.themoment.datagsm.common.domain.project.entity.constant.ProjectRequestStatus
import team.themoment.datagsm.common.domain.project.entity.constant.ProjectReviewRequestType
import team.themoment.datagsm.common.domain.project.entity.constant.ProjectStatus
import team.themoment.datagsm.common.domain.project.repository.custom.impl.ProjectReviewRequestQueryRepositoryImpl
import team.themoment.datagsm.common.domain.student.dto.internal.ParticipantInfoDto
import team.themoment.datagsm.common.domain.student.entity.StudentJpaEntity
import team.themoment.datagsm.common.domain.student.entity.StudentNumber
import team.themoment.datagsm.common.domain.student.entity.constant.Major
import team.themoment.datagsm.common.domain.student.entity.constant.Sex
import team.themoment.datagsm.common.global.support.DockerAvailableCondition
import team.themoment.datagsm.common.global.support.MySqlTestSupport
import java.time.LocalDateTime

@EnabledIf(DockerAvailableCondition::class)
class ProjectReviewRequestQueryRepositoryTest :
    DescribeSpec({
        lateinit var mysql: GenericContainer<Nothing>
        lateinit var factory: SessionFactory
        val tiedAt = LocalDateTime.of(2026, 12, 1, 9, 0)

        val requesterClub =
            ClubJpaEntity().apply {
                name = "동아리"
                type = ClubType.MAJOR_CLUB
                foundedYear = 2024
                status = ClubStatus.ACTIVE
            }
        val requester =
            StudentJpaEntity().apply {
                name = "김학생"
                email = "kim@gsm.hs.kr"
                sex = Sex.MAN
                major = Major.SW_DEVELOPMENT
                studentNumber = StudentNumber(2, 1, 3)
                majorClub = requesterClub
            }

        fun search(
            requestStatus: ProjectRequestStatus? = ProjectRequestStatus.PENDING,
            type: ProjectReviewRequestType? = null,
            projectName: String? = null,
            page: Int = 0,
            size: Int = 100,
        ): Page<ProjectReviewRequestSummaryDto> =
            factory.fromSession { session ->
                ProjectReviewRequestQueryRepositoryImpl(session)
                    .searchReviewRequestWithPaging(requestStatus, type, projectName, PageRequest.of(page, size))
            }

        fun editRequest(
            projectName: String,
            target: ProjectJpaEntity? = null,
            status: ProjectRequestStatus = ProjectRequestStatus.PENDING,
            at: LocalDateTime = tiedAt,
        ) = ProjectEditRequestJpaEntity().apply {
            originalProject = target
            requestedBy = requester
            name = projectName
            description = "설명"
            startYear = 2026
            iconKey = "icons/edit.png"
            requestStatus = status
            requestedAt = at
        }

        beforeSpec {
            mysql = MySqlTestSupport.startMysql("mysql:8.4")
            val url = MySqlTestSupport.jdbcUrl(mysql)
            Flyway
                .configure()
                .dataSource(url, MySqlTestSupport.USERNAME, MySqlTestSupport.PASSWORD)
                .load()
                .migrate()
            factory = MySqlTestSupport.sessionFactory(url)
            factory.inTransaction { session ->
                session.persist(requesterClub)
                session.persist(requester)
                val project =
                    ProjectJpaEntity().apply {
                        name = "급식 알리미"
                        description = "설명"
                        startYear = 2025
                        status = ProjectStatus.ACTIVE
                        iconKey = "icons/project.png"
                    }
                session.persist(project)
                session.persist(editRequest("급식 100% 알리미"))
                session.persist(editRequest("급식 알리미 v2", target = project))
                session.persist(editRequest("DataGSM", status = ProjectRequestStatus.ACCEPTED, at = tiedAt.plusDays(1)))
                session.persist(ProjectDeletionRequestJpaEntity(requireNotNull(project.id), "급식 알리미", requireNotNull(requester.id)))
                session.persist(ProjectDeletionRequestJpaEntity(999L, "사라진 프로젝트", 999L))
                session.flush()
                session
                    .createNativeMutationQuery("update tb_project_deletion_request set requested_at = :at")
                    .setParameter("at", tiedAt)
                    .executeUpdate()
            }
        }

        afterSpec {
            factory.close()
            mysql.stop()
        }

        describe("ProjectReviewRequestQueryRepositoryImpl 클래스의") {
            describe("searchReviewRequestWithPaging 메서드는") {
                it("신규·수정·삭제 신청을 합쳐 신청 시각, 종류, ID 순으로 반환한다") {
                    // When
                    val result = search(requestStatus = null)

                    // Then
                    result.totalElements shouldBe 5L
                    result.content.map { it.type to it.projectName } shouldBe
                        listOf(
                            ProjectReviewRequestType.CREATION to "DataGSM",
                            ProjectReviewRequestType.CREATION to "급식 100% 알리미",
                            ProjectReviewRequestType.DELETION to "사라진 프로젝트",
                            ProjectReviewRequestType.DELETION to "급식 알리미",
                            ProjectReviewRequestType.MODIFICATION to "급식 알리미 v2",
                        )
                }

                it("신청자와 아이콘을 채우고 삭제된 학생과 프로젝트는 null로 반환한다") {
                    // Given
                    val requesterInfo =
                        ParticipantInfoDto(
                            requireNotNull(requester.id),
                            "김학생",
                            "kim@gsm.hs.kr",
                            2103,
                            Major.SW_DEVELOPMENT,
                            Sex.MAN,
                        )

                    // When
                    val creation = search(type = ProjectReviewRequestType.CREATION).content.single()
                    val (missing, deletion) = search(type = ProjectReviewRequestType.DELETION).content

                    // Then
                    creation.requestedBy shouldBe requesterInfo
                    creation.iconKey shouldBe "icons/edit.png"
                    creation.requestedAt shouldBe tiedAt
                    creation.requestStatus shouldBe ProjectRequestStatus.PENDING
                    deletion.requestedBy shouldBe requesterInfo
                    deletion.iconKey shouldBe "icons/project.png"
                    missing.requestedBy shouldBe null
                    missing.iconKey shouldBe null
                }

                it("신청 상태와 종류로 거른다") {
                    // When
                    val accepted = search(requestStatus = ProjectRequestStatus.ACCEPTED)
                    val counts = ProjectReviewRequestType.entries.associateWith { search(type = it).totalElements }

                    // Then
                    accepted.content.single().projectName shouldBe "DataGSM"
                    counts shouldBe
                        mapOf(
                            ProjectReviewRequestType.CREATION to 1L,
                            ProjectReviewRequestType.MODIFICATION to 1L,
                            ProjectReviewRequestType.DELETION to 2L,
                        )
                }

                it("프로젝트 이름을 부분 일치로 찾고 %를 일반 문자로 다룬다") {
                    // When & Then
                    search(projectName = "알리미").totalElements shouldBe 3L
                    search(projectName = "%").content.single().projectName shouldBe "급식 100% 알리미"
                    search(requestStatus = null, projectName = "datagsm").content.single().projectName shouldBe "DataGSM"
                    search(projectName = "없는 이름").totalElements shouldBe 0L
                }

                it("신청 시각이 같아도 페이지 사이에 겹치거나 빠지는 신청이 없다") {
                    // Given
                    val all = search().content.map { it.type to it.id }

                    // When
                    val pages = (0..2).map { search(page = it, size = 2) }

                    // Then
                    pages.flatMap { page -> page.content.map { it.type to it.id } } shouldBe all
                    pages.first().totalElements shouldBe 4L
                    pages.first().totalPages shouldBe 2
                }

                it("신청 수와 관계없이 목록 쿼리 1개와 개수 쿼리 2개만 실행한다") {
                    // Given
                    factory.statistics.isStatisticsEnabled = true
                    factory.statistics.clear()

                    // When
                    search(size = 2)

                    // Then
                    factory.statistics.prepareStatementCount shouldBe 3L
                }
            }
        }
    })
