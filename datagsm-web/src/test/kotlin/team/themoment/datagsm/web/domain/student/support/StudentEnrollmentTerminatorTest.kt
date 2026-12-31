package team.themoment.datagsm.web.domain.student.support

import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.collections.shouldContainExactly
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
import team.themoment.datagsm.common.domain.event.dto.payload.ClubEventObject
import team.themoment.datagsm.common.domain.event.dto.payload.EventChangedData
import team.themoment.datagsm.common.domain.event.dto.payload.EventStudentRef
import team.themoment.datagsm.common.domain.event.entity.constant.EventType
import team.themoment.datagsm.common.domain.student.entity.StudentDataEditRequestJpaEntity
import team.themoment.datagsm.common.domain.student.entity.StudentJpaEntity
import team.themoment.datagsm.common.domain.student.entity.StudentNumber
import team.themoment.datagsm.common.domain.student.entity.constant.Sex
import team.themoment.datagsm.common.domain.student.entity.constant.StudentRole
import team.themoment.datagsm.common.domain.student.repository.StudentDataEditRequestJpaRepository
import team.themoment.datagsm.common.domain.student.repository.StudentJpaRepository

class StudentEnrollmentTerminatorTest :
    DescribeSpec({

        fun createClub(
            clubId: Long,
            clubName: String,
            clubType: ClubType,
        ) = ClubJpaEntity().apply {
            id = clubId
            name = clubName
            type = clubType
            foundedYear = 2024
            status = ClubStatus.ACTIVE
        }

        fun createStudent(
            studentId: Long,
            studentName: String,
            number: StudentNumber,
        ) = StudentJpaEntity().apply {
            id = studentId
            name = studentName
            email = "s$studentId@gsm.hs.kr"
            sex = Sex.MAN
            studentNumber = number
            specialty = "백엔드"
        }

        describe("StudentEnrollmentTerminator 클래스의") {
            describe("terminate 메서드는") {

                context("부장인 학생과 부원인 학생을 함께 졸업 처리할 때") {
                    it("부장직을 해제하고 남은 부원만 담은 CLUB_UPDATED를 한 번 발행해야 한다") {
                        // Given
                        val studentJpaRepository = mockk<StudentJpaRepository>()
                        val studentDataEditRequestJpaRepository = mockk<StudentDataEditRequestJpaRepository>(relaxed = true)
                        val clubJpaRepository = mockk<ClubJpaRepository>()
                        val applicationEventPublisher = mockk<ApplicationEventPublisher>()
                        val terminator =
                            StudentEnrollmentTerminator(
                                studentJpaRepository,
                                studentDataEditRequestJpaRepository,
                                clubJpaRepository,
                                applicationEventPublisher,
                            )

                        val majorClub = createClub(1L, "더모먼트", ClubType.MAJOR_CLUB)
                        val autonomousClub = createClub(2L, "밴드부", ClubType.AUTONOMOUS_CLUB)
                        val leader = createStudent(1L, "부장", StudentNumber(3, 1, 1))
                        val graduatingMember = createStudent(2L, "졸업부원", StudentNumber(3, 1, 2))
                        val remainingMember = createStudent(3L, "재학부원", StudentNumber(2, 1, 1))
                        listOf(leader, graduatingMember, remainingMember).forEach { it.majorClub = majorClub }
                        listOf(leader, remainingMember).forEach { it.autonomousClub = autonomousClub }
                        majorClub.leader = leader
                        autonomousClub.leader = leader

                        val students = listOf(leader, graduatingMember)
                        val clubs = listOf(majorClub, autonomousClub)
                        val eventSlot = slot<EventDispatchRequested>()
                        every { clubJpaRepository.findAllByLeaderIn(students) } returns clubs
                        every { studentJpaRepository.findByMajorClubIn(clubs) } returns
                            listOf(leader, graduatingMember, remainingMember)
                        every { studentJpaRepository.findByAutonomousClubIn(clubs) } returns listOf(leader, remainingMember)
                        justRun { applicationEventPublisher.publishEvent(capture(eventSlot)) }

                        // When
                        terminator.terminate(students, StudentRole.GRADUATE)

                        // Then
                        clubs.map { it.leader } shouldContainExactly listOf(null, null)
                        students.map { it.role } shouldContainExactly listOf(StudentRole.GRADUATE, StudentRole.GRADUATE)
                        students.map { it.specialty } shouldContainExactly listOf(null, null)
                        remainingMember.majorClub shouldBe majorClub

                        verify(exactly = 1) { applicationEventPublisher.publishEvent(any<EventDispatchRequested>()) }
                        eventSlot.captured.eventType shouldBe EventType.CLUB_UPDATED
                        val data = eventSlot.captured.data as EventChangedData
                        data.old.map { it.index } shouldContainExactly listOf(0, 1)
                        data.new.map { it.index } shouldContainExactly listOf(0, 1)

                        val leaderRef = EventStudentRef(3101, "부장")
                        val graduatingRef = EventStudentRef(3102, "졸업부원")
                        val remainingRef = EventStudentRef(2101, "재학부원")
                        val olds = data.old.map { it.obj as ClubEventObject }
                        val news = data.new.map { it.obj as ClubEventObject }
                        olds.map { it.leader } shouldContainExactly listOf(leaderRef, leaderRef)
                        olds.map { it.participants } shouldContainExactly
                            listOf(listOf(graduatingRef, remainingRef), listOf(remainingRef))
                        news.map { it.leader } shouldContainExactly listOf(null, null)
                        news.map { it.participants } shouldContainExactly listOf(listOf(remainingRef), listOf(remainingRef))
                    }
                }

                context("부장이 아닌 부원만 자퇴 처리할 때") {
                    it("학생 정보만 초기화하고 CLUB_UPDATED는 발행하지 않아야 한다") {
                        // Given
                        val studentJpaRepository = mockk<StudentJpaRepository>()
                        val studentDataEditRequestJpaRepository = mockk<StudentDataEditRequestJpaRepository>(relaxed = true)
                        val clubJpaRepository = mockk<ClubJpaRepository>()
                        val applicationEventPublisher = mockk<ApplicationEventPublisher>()
                        val terminator =
                            StudentEnrollmentTerminator(
                                studentJpaRepository,
                                studentDataEditRequestJpaRepository,
                                clubJpaRepository,
                                applicationEventPublisher,
                            )
                        val member =
                            createStudent(1L, "부원", StudentNumber(2, 1, 1)).apply {
                                majorClub = createClub(1L, "더모먼트", ClubType.MAJOR_CLUB)
                            }
                        every { clubJpaRepository.findAllByLeaderIn(listOf(member)) } returns emptyList()

                        // When
                        terminator.terminate(listOf(member), StudentRole.WITHDRAWN)

                        // Then
                        member.role shouldBe StudentRole.WITHDRAWN
                        member.majorClub shouldBe null
                        member.studentNumber shouldBe null
                        verify(exactly = 0) { applicationEventPublisher.publishEvent(any<EventDispatchRequested>()) }
                    }
                }

                context("처리되지 않은 정보 수정 요청이 있는 학생을 졸업 처리할 때") {
                    it("부장이 아니어도 해당 요청을 삭제해야 한다") {
                        // Given
                        val studentDataEditRequestJpaRepository = mockk<StudentDataEditRequestJpaRepository>()
                        val clubJpaRepository = mockk<ClubJpaRepository>()
                        val terminator =
                            StudentEnrollmentTerminator(
                                mockk<StudentJpaRepository>(),
                                studentDataEditRequestJpaRepository,
                                clubJpaRepository,
                                mockk<ApplicationEventPublisher>(),
                            )
                        val students =
                            listOf(
                                createStudent(1L, "요청받은학생", StudentNumber(3, 1, 1)),
                                createStudent(2L, "요청없는학생", StudentNumber(3, 1, 2)),
                            )
                        val editRequests =
                            listOf(
                                StudentDataEditRequestJpaEntity().apply {
                                    studentId = 1L
                                    requestStudentNumber = true
                                },
                            )
                        every { clubJpaRepository.findAllByLeaderIn(students) } returns emptyList()
                        every { studentDataEditRequestJpaRepository.findAllByStudentIdIn(listOf(1L, 2L)) } returns editRequests
                        justRun { studentDataEditRequestJpaRepository.deleteAll(editRequests) }

                        // When
                        terminator.terminate(students, StudentRole.GRADUATE)

                        // Then
                        verify(exactly = 1) { studentDataEditRequestJpaRepository.deleteAll(editRequests) }
                    }
                }
            }
        }
    })
