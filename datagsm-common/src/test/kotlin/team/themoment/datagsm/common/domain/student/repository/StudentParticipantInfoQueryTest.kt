package team.themoment.datagsm.common.domain.student.repository

import io.kotest.core.annotation.EnabledIf
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.maps.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import org.flywaydb.core.Flyway
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory
import team.themoment.datagsm.common.domain.club.entity.ClubJpaEntity
import team.themoment.datagsm.common.domain.club.entity.constant.ClubStatus
import team.themoment.datagsm.common.domain.club.entity.constant.ClubType
import team.themoment.datagsm.common.domain.student.dto.internal.ParticipantInfoDto
import team.themoment.datagsm.common.domain.student.entity.StudentJpaEntity
import team.themoment.datagsm.common.domain.student.entity.StudentNumber
import team.themoment.datagsm.common.domain.student.entity.constant.Major
import team.themoment.datagsm.common.domain.student.entity.constant.Sex
import team.themoment.datagsm.common.domain.student.repository.custom.StudentJpaCustomRepository
import team.themoment.datagsm.common.global.support.DockerAvailableCondition
import team.themoment.datagsm.common.global.support.MySqlTestSupport

@EnabledIf(DockerAvailableCondition::class)
class StudentParticipantInfoQueryTest :
    DescribeSpec({
        describe("StudentJpaRepository 클래스의") {
            describe("findParticipantInfosByIdIn 메서드는") {
                context("동아리에 소속된 학생과 학번이 없는 학생을 함께 조회하면") {
                    it("동아리 추가 조회 없이 쿼리 한 번으로 학생 정보를 반환한다") {
                        val mysql = MySqlTestSupport.startMysql("mysql:8.0")
                        try {
                            // Given
                            val url = MySqlTestSupport.jdbcUrl(mysql)
                            Flyway
                                .configure()
                                .dataSource(url, MySqlTestSupport.USERNAME, MySqlTestSupport.PASSWORD)
                                .load()
                                .migrate()
                            MySqlTestSupport.sessionFactory(url).use { factory ->
                                val majorClubs =
                                    listOf("동아리1", "동아리2").map { clubName ->
                                        ClubJpaEntity().apply {
                                            name = clubName
                                            type = ClubType.MAJOR_CLUB
                                            foundedYear = 2024
                                            status = ClubStatus.ACTIVE
                                        }
                                    }
                                val numbered =
                                    StudentJpaEntity().apply {
                                        name = "김학생"
                                        email = "kim@gsm.hs.kr"
                                        sex = Sex.MAN
                                        major = Major.SW_DEVELOPMENT
                                        studentNumber = StudentNumber(2, 1, 3)
                                        majorClub = majorClubs[0]
                                    }
                                val unnumbered =
                                    StudentJpaEntity().apply {
                                        name = "이학생"
                                        email = "lee@gsm.hs.kr"
                                        sex = Sex.WOMAN
                                        majorClub = majorClubs[1]
                                    }
                                factory.inTransaction { session ->
                                    majorClubs.forEach(session::persist)
                                    session.persist(numbered)
                                    session.persist(unnumbered)
                                }
                                val numberedId = requireNotNull(numbered.id)
                                val unnumberedId = requireNotNull(unnumbered.id)

                                factory.inSession { session ->
                                    val repository =
                                        JpaRepositoryFactory(session)
                                            .getRepository(StudentJpaRepository::class.java, mockk<StudentJpaCustomRepository>())
                                    val statistics = factory.statistics
                                    statistics.isStatisticsEnabled = true
                                    statistics.clear()

                                    // When
                                    val result =
                                        repository.findParticipantInfosByIdIn(listOf(numberedId, unnumberedId, 999L))

                                    // Then
                                    statistics.prepareStatementCount shouldBe 1L
                                    result.associateBy { it.id } shouldContainExactly
                                        mapOf(
                                            numberedId to
                                                ParticipantInfoDto(
                                                    numberedId,
                                                    "김학생",
                                                    "kim@gsm.hs.kr",
                                                    2103,
                                                    Major.SW_DEVELOPMENT,
                                                    Sex.MAN,
                                                ),
                                            unnumberedId to
                                                ParticipantInfoDto(unnumberedId, "이학생", "lee@gsm.hs.kr", null, null, Sex.WOMAN),
                                        )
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
