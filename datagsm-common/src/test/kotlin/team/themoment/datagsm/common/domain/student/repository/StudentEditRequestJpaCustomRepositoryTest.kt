package team.themoment.datagsm.common.domain.student.repository

import com.querydsl.jpa.impl.JPAQueryFactory
import io.kotest.core.annotation.EnabledIf
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import org.flywaydb.core.Flyway
import org.springframework.data.domain.PageRequest
import team.themoment.datagsm.common.domain.student.dto.request.QueryStudentEditRequestReqDto
import team.themoment.datagsm.common.domain.student.entity.StudentEditRequestJpaEntity
import team.themoment.datagsm.common.domain.student.entity.StudentJpaEntity
import team.themoment.datagsm.common.domain.student.entity.StudentNumber
import team.themoment.datagsm.common.domain.student.entity.constant.Sex
import team.themoment.datagsm.common.domain.student.entity.constant.StudentEditField
import team.themoment.datagsm.common.domain.student.repository.custom.impl.StudentEditRequestJpaCustomRepositoryImpl
import team.themoment.datagsm.common.global.support.DockerAvailableCondition
import team.themoment.datagsm.common.global.support.MySqlTestSupport

@EnabledIf(DockerAvailableCondition::class)
class StudentEditRequestJpaCustomRepositoryTest :
    DescribeSpec({
        describe("StudentEditRequestJpaCustomRepositoryImpl 클래스의") {
            describe("search 메서드는") {
                context("MySQL에 학번이 있는 학생과 없는 학생의 신청이 함께 저장되면") {
                    it("학번 일부와 이름을 검색하고 동아리 해제 신청을 항목별로 집계한다") {
                        val mysql = MySqlTestSupport.startMysql("mysql:8.4")
                        try {
                            val url = MySqlTestSupport.jdbcUrl(mysql)
                            Flyway
                                .configure()
                                .dataSource(url, MySqlTestSupport.USERNAME, MySqlTestSupport.PASSWORD)
                                .load()
                                .migrate()
                            MySqlTestSupport.sessionFactory(url).use { factory ->
                                val numbered =
                                    StudentJpaEntity().apply {
                                        name = "김학생"
                                        email = "kim@gsm.hs.kr"
                                        sex = Sex.MAN
                                        studentNumber = StudentNumber(2, 1, 3)
                                    }
                                val unnumbered =
                                    StudentJpaEntity().apply {
                                        name = "이학생"
                                        email = "lee@gsm.hs.kr"
                                        sex = Sex.WOMAN
                                    }
                                val removal =
                                    StudentEditRequestJpaEntity().apply {
                                        student = numbered
                                        changeMajorClub = true
                                    }
                                val room =
                                    StudentEditRequestJpaEntity().apply {
                                        student = numbered
                                        requestedRoomNumber = 405
                                    }
                                val withoutNumber =
                                    StudentEditRequestJpaEntity().apply {
                                        student = unnumbered
                                        changeAutonomousClub = true
                                    }
                                factory.inTransaction { session ->
                                    session.persist(numbered)
                                    session.persist(unnumbered)
                                    session.persist(removal)
                                    session.persist(room)
                                    session.persist(withoutNumber)
                                    repeat(7) { index ->
                                        val applicant =
                                            StudentJpaEntity().apply {
                                                name = "학생$index"
                                                email = "student$index@gsm.hs.kr"
                                                sex = Sex.MAN
                                            }
                                        session.persist(applicant)
                                        session.persist(
                                            StudentEditRequestJpaEntity().apply {
                                                student = applicant
                                                requestedRoomNumber = 301
                                            },
                                        )
                                    }
                                }

                                factory.inSession { session ->
                                    val repository = StudentEditRequestJpaCustomRepositoryImpl(JPAQueryFactory(session))
                                    val page = PageRequest.of(0, 10)
                                    val statistics = factory.statistics
                                    statistics.isStatisticsEnabled = true
                                    statistics.clear()
                                    val all = repository.search(QueryStudentEditRequestReqDto(), PageRequest.of(0, 100))
                                    all.totalElements shouldBe 10L
                                    statistics.prepareStatementCount shouldBe 1L
                                    statistics.clear()
                                    val firstPage = repository.search(QueryStudentEditRequestReqDto(), PageRequest.of(0, 5))
                                    firstPage.totalElements shouldBe 10L
                                    statistics.prepareStatementCount shouldBe 2L

                                    val partial = repository.search(QueryStudentEditRequestReqDto(keyword = "103"), page)
                                    val byName = repository.search(QueryStudentEditRequestReqDto(keyword = "이학"), page)
                                    val filtered =
                                        repository.search(
                                            QueryStudentEditRequestReqDto(keyword = "103", field = StudentEditField.MAJOR_CLUB),
                                            PageRequest.of(0, 1),
                                        )

                                    partial.totalElements shouldBe 2L
                                    partial.content.map { it.requestedBy.studentNumber } shouldBe listOf(2103, 2103)
                                    val applicant = byName.content.single()
                                    applicant.id shouldBe withoutNumber.id
                                    applicant.requestedBy.studentNumber shouldBe null
                                    filtered.content.single().id shouldBe removal.id
                                    filtered.content.single().fields shouldBe listOf(StudentEditField.MAJOR_CLUB)
                                    filtered.totalElements shouldBe 1L
                                    filtered.totalPages shouldBe 1
                                }
                            }
                        } finally {
                            mysql.stop()
                        }
                    }
                }
            }
        }
    })
