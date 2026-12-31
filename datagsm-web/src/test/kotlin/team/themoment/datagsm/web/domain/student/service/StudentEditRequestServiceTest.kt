package team.themoment.datagsm.web.domain.student.service

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.springframework.context.ApplicationEventPublisher
import org.springframework.data.domain.PageImpl
import org.springframework.data.domain.PageRequest
import org.springframework.http.HttpStatus
import team.themoment.datagsm.common.domain.club.entity.ClubJpaEntity
import team.themoment.datagsm.common.domain.club.entity.constant.ClubStatus
import team.themoment.datagsm.common.domain.club.entity.constant.ClubType
import team.themoment.datagsm.common.domain.club.repository.ClubJpaRepository
import team.themoment.datagsm.common.domain.event.dto.internal.EventDispatchRequested
import team.themoment.datagsm.common.domain.student.dto.request.QueryStudentEditRequestReqDto
import team.themoment.datagsm.common.domain.student.dto.request.RejectStudentEditReqDto
import team.themoment.datagsm.common.domain.student.dto.response.StudentEditClubResDto
import team.themoment.datagsm.common.domain.student.dto.response.StudentEditSummaryResDto
import team.themoment.datagsm.common.domain.student.entity.DormitoryRoomNumber
import team.themoment.datagsm.common.domain.student.entity.StudentEditRequestJpaEntity
import team.themoment.datagsm.common.domain.student.entity.StudentJpaEntity
import team.themoment.datagsm.common.domain.student.entity.constant.Sex
import team.themoment.datagsm.common.domain.student.entity.constant.StudentEditField
import team.themoment.datagsm.common.domain.student.entity.constant.StudentEditStatus
import team.themoment.datagsm.common.domain.student.entity.constant.StudentRole
import team.themoment.datagsm.common.domain.student.repository.StudentEditRequestJpaRepository
import team.themoment.datagsm.web.domain.student.service.impl.AcceptStudentEditRequestServiceImpl
import team.themoment.datagsm.web.domain.student.service.impl.ApplyStudentEditRequestServiceImpl
import team.themoment.datagsm.web.domain.student.service.impl.ModifyStudentServiceImpl
import team.themoment.datagsm.web.domain.student.service.impl.QueryStudentEditRequestServiceImpl
import team.themoment.datagsm.web.domain.student.service.impl.RejectStudentEditRequestServiceImpl
import team.themoment.datagsm.web.global.security.provider.CurrentUserProvider
import team.themoment.sdk.exception.ExpectedException
import tools.jackson.databind.ObjectMapper
import java.util.Optional

class StudentEditRequestServiceTest :
    DescribeSpec({
        lateinit var student: StudentJpaEntity
        lateinit var requests: StudentEditRequestJpaRepository
        lateinit var clubs: ClubJpaRepository
        lateinit var publisher: ApplicationEventPublisher
        lateinit var applyService: ApplyStudentEditRequestService
        lateinit var queryService: QueryStudentEditRequestService
        lateinit var acceptService: AcceptStudentEditRequestService
        lateinit var rejectService: RejectStudentEditRequestService
        val saved = mutableListOf<StudentEditRequestJpaEntity>()
        val mapper = ObjectMapper()

        fun roomRequest(room: Int) = mapper.readTree("""{"fields":["DORMITORY_ROOM_NUMBER"],"dormitoryRoomNumber":$room}""")

        val roomRequest = roomRequest(405)
        val majorRequest = mapper.readTree("""{"fields":["MAJOR_CLUB"],"majorClubId":12}""")
        val reason = RejectStudentEditReqDto("신청 내용을 확인해 주십시오.")

        fun club(
            id: Long,
            type: ClubType,
        ) = ClubJpaEntity().apply {
            this.id = id
            name = "동아리$id"
            this.type = type
            status = ClubStatus.ACTIVE
        }

        beforeEach {
            saved.clear()
            student =
                StudentJpaEntity().apply {
                    id = 3L
                    name = "홍길동"
                    email = "student@gsm.hs.kr"
                    sex = Sex.MAN
                    dormitoryRoomNumber = DormitoryRoomNumber(301)
                    majorClub = club(7L, ClubType.MAJOR_CLUB)
                    autonomousClub = club(8L, ClubType.AUTONOMOUS_CLUB)
                }
            val provider = mockk<CurrentUserProvider>()
            requests = mockk()
            clubs = mockk()
            publisher = mockk(relaxed = true)
            every { provider.getCurrentStudent() } returns student
            every { requests.save(any<StudentEditRequestJpaEntity>()) } answers {
                val request = firstArg<StudentEditRequestJpaEntity>()
                saved.add(request)
                request.id = saved.size.toLong()
                request
            }
            every { requests.findByIdForUpdate(any()) } answers { saved.find { it.id == firstArg<Long>() } }
            every { requests.findById(any()) } answers { Optional.ofNullable(saved.find { it.id == firstArg<Long>() }) }
            applyService = ApplyStudentEditRequestServiceImpl(provider, requests, clubs, mockk(relaxed = true))
            queryService = QueryStudentEditRequestServiceImpl(requests, clubs)
            val modifyService = ModifyStudentServiceImpl(mockk(), clubs, publisher)
            acceptService = AcceptStudentEditRequestServiceImpl(requests, clubs, modifyService, publisher)
            rejectService = RejectStudentEditRequestServiceImpl(requests, clubs)
        }

        describe("학생 정보 변경 신청 서비스의") {
            describe("ApplyStudentEditRequestService 클래스의 execute 메서드는") {
                context("같은 학생이 동일한 희망 값으로 두 번 신청하면") {
                    it("학생 정보를 보존하고 별도 신청을 두 건 생성한다") {
                        val first = applyService.execute(roomRequest)
                        val second = applyService.execute(roomRequest)

                        first.id shouldBe 1L
                        second.id shouldBe 2L
                        saved.map { it.requestStatus } shouldBe listOf(StudentEditStatus.PENDING, StudentEditStatus.PENDING)
                        student.dormitoryRoomNumber?.dormitoryRoomNumber shouldBe 301
                        verify(exactly = 0) { publisher.publishEvent(any<EventDispatchRequested>()) }
                    }
                }

                context("현재 값과 같은 항목을 함께 신청하면") {
                    it("실제로 변경하는 항목만 저장한다") {
                        every { clubs.findAllById(listOf(12L)) } returns listOf(club(12L, ClubType.MAJOR_CLUB))
                        val body =
                            mapper.readTree(
                                """{"fields":["DORMITORY_ROOM_NUMBER","MAJOR_CLUB"],"dormitoryRoomNumber":301,"majorClubId":12}""",
                            )

                        applyService.execute(body)

                        saved.single().requestedRoomNumber shouldBe null
                        saved.single().originalRoomNumber shouldBe null
                        saved.single().requestedMajorClubId shouldBe 12L
                    }
                }

                context("신청할 수 없는 경우") {
                    it("현재 배정과 같은 값이나 유형이 다른 동아리를 거부한다") {
                        every { clubs.findAllById(listOf(9L)) } returns listOf(club(9L, ClubType.AUTONOMOUS_CLUB))
                        val invalid = mapper.readTree("""{"fields":["MAJOR_CLUB"],"majorClubId":9}""")

                        shouldThrow<ExpectedException> { applyService.execute(roomRequest(301)) }
                        shouldThrow<ExpectedException> { applyService.execute(invalid) }.statusCode shouldBe HttpStatus.BAD_REQUEST
                        saved.size shouldBe 0
                    }

                    it("졸업한 학생은 신청할 수 없다") {
                        student.role = StudentRole.GRADUATE
                        shouldThrow<ExpectedException> { applyService.execute(roomRequest) }.statusCode shouldBe HttpStatus.BAD_REQUEST
                    }
                }
            }

            describe("AcceptStudentEditRequestService 클래스의 execute 메서드는") {
                context("전공동아리 변경을 승인하면") {
                    it("학생이 떠나는 동아리의 부장직만 승인 시 해제한다") {
                        val previous = requireNotNull(student.majorClub)
                        val retained = requireNotNull(student.autonomousClub)
                        previous.leader = student
                        retained.leader = student
                        val target = club(12L, ClubType.MAJOR_CLUB)
                        val targetLeader = StudentJpaEntity().apply { id = 15L }
                        target.leader = targetLeader
                        every { clubs.findAllById(listOf(12L)) } returns listOf(target)
                        val request = applyService.execute(majorRequest)
                        previous.leader shouldBe student
                        acceptService.execute(request.id)

                        previous.leader shouldBe null
                        retained.leader shouldBe student
                        target.leader shouldBe targetLeader
                    }

                    it("기존 호실과 자율동아리를 유지하고 전공동아리만 변경한다") {
                        val target = club(12L, ClubType.MAJOR_CLUB)
                        every { clubs.findAllById(listOf(12L)) } returns listOf(target)
                        val id = applyService.execute(majorRequest).id

                        val result = acceptService.execute(id)

                        result.majorClub?.id shouldBe 12L
                        result.autonomousClub?.id shouldBe 8L
                        result.dormitoryRoom shouldBe 301
                        shouldThrow<ExpectedException> { acceptService.execute(id) }.statusCode shouldBe HttpStatus.CONFLICT
                        verify(exactly = 1) { publisher.publishEvent(any<EventDispatchRequested>()) }
                    }
                }

                context("호실 변경과 동아리 해제를 함께 신청하면") {
                    it("선택한 항목만 반영하고 변경 이벤트를 한 번 발행한다") {
                        val previous = requireNotNull(student.autonomousClub)
                        previous.leader = student
                        val dto =
                            mapper.readTree(
                                """{"fields":["DORMITORY_ROOM_NUMBER","AUTONOMOUS_CLUB"],"dormitoryRoomNumber":405,"autonomousClubId":null}""",
                            )
                        val id = applyService.execute(dto).id
                        student.githubId = "updated"

                        val updated = acceptService.execute(id)

                        updated.dormitoryRoom shouldBe 405
                        updated.majorClub?.id shouldBe 7L
                        updated.autonomousClub shouldBe null
                        previous.leader shouldBe null
                        updated.githubId shouldBe "updated"
                        val detail = queryService.executeById(id)
                        detail.requestStatus shouldBe StudentEditStatus.ACCEPTED
                        detail.changes.first().currentValue shouldBe 301
                        detail.changes.last().requestedValue shouldBe null
                        detail.changes.last().requestedClubDeleted shouldBe false
                        verify(exactly = 1) { publisher.publishEvent(any<EventDispatchRequested>()) }
                    }
                }

                context("같은 항목의 대기 신청이 두 건이면") {
                    it("같은 값으로 두 건을 승인해도 학생 변경 이벤트는 한 번만 발행한다") {
                        val first = applyService.execute(roomRequest)
                        val second = applyService.execute(roomRequest)

                        acceptService.execute(first.id)
                        acceptService.execute(second.id)

                        saved.map { it.requestStatus } shouldBe listOf(StudentEditStatus.ACCEPTED, StudentEditStatus.ACCEPTED)
                        verify(exactly = 1) { publisher.publishEvent(any<EventDispatchRequested>()) }
                    }

                    it("각각 승인하고 마지막으로 승인한 값을 반영한다") {
                        val first = applyService.execute(roomRequest)
                        val second = applyService.execute(roomRequest(410))

                        acceptService.execute(first.id)
                        val pending = queryService.executeById(second.id)
                        pending.changes.single().currentValue shouldBe 405
                        acceptService.execute(second.id)

                        student.dormitoryRoomNumber?.dormitoryRoomNumber shouldBe 410
                        val accepted = queryService.executeById(second.id)
                        accepted.changes.single().currentValue shouldBe 301
                        shouldThrow<ExpectedException> { rejectService.execute(first.id, reason) }.statusCode shouldBe HttpStatus.CONFLICT
                    }
                }

                context("신청한 동아리가 삭제되면") {
                    it("기존 신청 내역을 보여 주고 부분 승인을 막으며 거절을 허용한다") {
                        val previous = requireNotNull(student.majorClub)
                        previous.leader = student
                        val dto =
                            mapper.readTree(
                                """{"fields":["DORMITORY_ROOM_NUMBER","MAJOR_CLUB"],"dormitoryRoomNumber":405,"majorClubId":9}""",
                            )
                        every { clubs.findAllById(listOf(9L)) } returns listOf(club(9L, ClubType.MAJOR_CLUB))
                        val id = applyService.execute(dto).id
                        every { clubs.findAllById(listOf(9L)) } returns emptyList()

                        val change = queryService.executeById(id).changes.last()
                        change.requestedClubDeleted shouldBe true
                        change.requestedValue shouldBe StudentEditClubResDto(9L, "동아리9")
                        shouldThrow<ExpectedException> { acceptService.execute(id) }.statusCode shouldBe HttpStatus.CONFLICT
                        student.dormitoryRoomNumber?.dormitoryRoomNumber shouldBe 301
                        saved.single().requestStatus shouldBe StudentEditStatus.PENDING

                        rejectService.execute(id, reason)
                        previous.leader shouldBe student
                        val detail = queryService.executeById(id)
                        detail.requestStatus shouldBe StudentEditStatus.REJECTED
                        detail.rejectReason shouldBe reason.reason
                        detail.changes.last().requestedClubDeleted shouldBe true
                        shouldThrow<ExpectedException> { acceptService.execute(id) }.statusCode shouldBe HttpStatus.CONFLICT
                        verify(exactly = 0) { publisher.publishEvent(any<EventDispatchRequested>()) }
                    }
                }
            }

            describe("QueryStudentEditRequestService 클래스의 execute 메서드는") {
                context("검색과 필터를 함께 지정하면") {
                    it("페이지 조건을 전달하고 전체 건수와 페이지 수를 반환한다") {
                        val query = QueryStudentEditRequestReqDto("2103", null, StudentEditField.MAJOR_CLUB, page = 1, size = 2)
                        val pageable = PageRequest.of(1, 2)
                        val item = mockk<StudentEditSummaryResDto>()
                        every { requests.search(query, pageable) } returns PageImpl(listOf(item), pageable, 3)

                        val page = queryService.execute(query)

                        page.totalPages shouldBe 2
                        page.totalElements shouldBe 3L
                        page.requests shouldBe listOf(item)
                    }
                }
            }
        }
    })
