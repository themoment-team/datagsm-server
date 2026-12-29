package team.themoment.datagsm.web.domain.student.service.impl

import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.justRun
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.springframework.context.ApplicationEventPublisher
import team.themoment.datagsm.common.domain.club.entity.ClubJpaEntity
import team.themoment.datagsm.common.domain.club.entity.constant.ClubStatus
import team.themoment.datagsm.common.domain.club.entity.constant.ClubType
import team.themoment.datagsm.common.domain.club.repository.ClubJpaRepository
import team.themoment.datagsm.common.domain.event.dto.internal.EventDispatchRequested
import team.themoment.datagsm.common.domain.event.dto.payload.EventChangedData
import team.themoment.datagsm.common.domain.event.dto.payload.StudentEventObject
import team.themoment.datagsm.common.domain.event.entity.constant.EventType
import team.themoment.datagsm.common.domain.student.entity.DormitoryRoomNumber
import team.themoment.datagsm.common.domain.student.entity.StudentJpaEntity
import team.themoment.datagsm.common.domain.student.entity.StudentNumber
import team.themoment.datagsm.common.domain.student.entity.constant.Major
import team.themoment.datagsm.common.domain.student.entity.constant.Sex
import team.themoment.datagsm.common.domain.student.entity.constant.StudentRole
import team.themoment.datagsm.common.domain.student.repository.StudentDataEditRequestJpaRepository
import team.themoment.datagsm.common.domain.student.repository.StudentJpaRepository
import team.themoment.datagsm.web.domain.student.support.StudentEnrollmentTerminator

class GraduateThirdGradeStudentsServiceImplTest :
    BehaviorSpec({
        val studentJpaRepository = mockk<StudentJpaRepository>()
        val applicationEventPublisher = mockk<ApplicationEventPublisher>()
        val clubJpaRepository = mockk<ClubJpaRepository>()
        val graduateThirdGradeStudentsService =
            GraduateThirdGradeStudentsServiceImpl(
                studentJpaRepository,
                StudentEnrollmentTerminator(
                    studentJpaRepository,
                    mockk<StudentDataEditRequestJpaRepository>(relaxed = true),
                    clubJpaRepository,
                    applicationEventPublisher,
                ),
                applicationEventPublisher,
            )

        Given("3학년 학생들이 존재하는 경우") {
            val student1 =
                StudentJpaEntity().apply {
                    id = 1L
                    name = "학생1"
                    email = "student1@gsm.hs.kr"
                    sex = Sex.MAN
                    role = StudentRole.GENERAL_STUDENT
                    studentNumber = StudentNumber(3, 1, 1)
                    major = Major.SW_DEVELOPMENT
                    dormitoryRoomNumber = DormitoryRoomNumber(301)
                    specialty = "백엔드"
                }

            val student2 =
                StudentJpaEntity().apply {
                    id = 2L
                    name = "학생2"
                    email = "student2@gsm.hs.kr"
                    sex = Sex.WOMAN
                    role = StudentRole.STUDENT_COUNCIL
                    studentNumber = StudentNumber(3, 1, 2)
                    major = Major.SMART_IOT
                    dormitoryRoomNumber = DormitoryRoomNumber(302)
                }

            val student3 =
                StudentJpaEntity().apply {
                    id = 3L
                    name = "학생3"
                    email = "student3@gsm.hs.kr"
                    sex = Sex.MAN
                    role = StudentRole.DORMITORY_MANAGER
                    studentNumber = StudentNumber(3, 2, 1)
                    major = Major.AI
                    dormitoryRoomNumber = DormitoryRoomNumber(401)
                }

            val thirdGradeStudents = listOf(student1, student2, student3)
            val club1 =
                ClubJpaEntity().apply {
                    id = 1L
                    name = "동아리1"
                    type = ClubType.MAJOR_CLUB
                    status = ClubStatus.ACTIVE
                    leader = student1
                }
            val club2 =
                ClubJpaEntity().apply {
                    id = 2L
                    name = "동아리2"
                    type = ClubType.MAJOR_CLUB
                    status = ClubStatus.ACTIVE
                    leader = student2
                }

            val eventSlot = slot<EventDispatchRequested>()
            every { studentJpaRepository.findStudentsByGrade(3) } returns thirdGradeStudents
            every { clubJpaRepository.findAllByLeaderIn(thirdGradeStudents) } returns listOf(club1, club2)
            every { studentJpaRepository.findByMajorClubIn(any()) } returns emptyList()
            every { studentJpaRepository.findByAutonomousClubIn(any()) } returns emptyList()
            justRun { applicationEventPublisher.publishEvent(capture(eventSlot)) }

            When("모든 3학년 학생을 졸업 처리하면") {
                val result = graduateThirdGradeStudentsService.execute()

                Then("졸업 처리된 학생 수가 반환된다") {
                    result.graduatedCount shouldBe 3
                }

                Then("모든 학생의 정보가 졸업생으로 변경된다") {
                    thirdGradeStudents.forEach { student ->
                        student.role shouldBe StudentRole.GRADUATE
                        student.major shouldBe null
                        student.studentNumber shouldBe null
                        student.dormitoryRoomNumber shouldBe null
                    }
                }

                Then("전공이 초기화되고 동아리 부장직이 한 번의 조회로 해제된다") {
                    student1.specialty shouldBe null
                    club1.leader shouldBe null
                    club2.leader shouldBe null
                    verify(exactly = 1) { clubJpaRepository.findAllByLeaderIn(any()) }
                }

                Then("Repository의 findStudentsByGrade가 호출된다") {
                    verify(exactly = 1) { studentJpaRepository.findStudentsByGrade(3) }
                }

                Then("STUDENT_UPDATED 이벤트가 1회 발행되며 old/new가 index로 매핑된다") {
                    verify(exactly = 1) {
                        applicationEventPublisher.publishEvent(
                            match<EventDispatchRequested> {
                                it.eventType ==
                                    EventType.STUDENT_UPDATED
                            },
                        )
                    }
                    val data = eventSlot.captured.data as EventChangedData
                    data.old.size shouldBe 3
                    data.new.size shouldBe 3
                    data.old.map { it.index } shouldBe listOf(0, 1, 2)
                    data.new.map { it.index } shouldBe listOf(0, 1, 2)
                    (data.old[0].obj as StudentEventObject).role shouldBe StudentRole.GENERAL_STUDENT.name
                    (data.new[0].obj as StudentEventObject).role shouldBe StudentRole.GRADUATE.name
                }
            }
        }

        Given("3학년 학생이 없는 경우") {
            every { studentJpaRepository.findStudentsByGrade(3) } returns emptyList()

            When("모든 3학년 학생을 졸업 처리하면") {
                val result = graduateThirdGradeStudentsService.execute()

                Then("졸업 처리된 학생 수가 0이다") {
                    result.graduatedCount shouldBe 0
                }
            }
        }
    })
