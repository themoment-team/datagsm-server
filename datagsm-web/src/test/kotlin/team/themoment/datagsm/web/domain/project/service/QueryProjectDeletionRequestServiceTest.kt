package team.themoment.datagsm.web.domain.project.service

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import io.mockk.Called
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.spyk
import io.mockk.verify
import org.springframework.data.domain.PageImpl
import org.springframework.data.domain.Pageable
import org.springframework.http.HttpStatus
import team.themoment.datagsm.common.domain.project.dto.request.QueryProjectEditRequestReqDto
import team.themoment.datagsm.common.domain.project.entity.ProjectDeletionRequestJpaEntity
import team.themoment.datagsm.common.domain.project.entity.constant.ProjectRequestStatus
import team.themoment.datagsm.common.domain.project.repository.ProjectDeletionRequestJpaRepository
import team.themoment.datagsm.common.domain.student.dto.internal.ParticipantInfoDto
import team.themoment.datagsm.common.domain.student.entity.constant.Major
import team.themoment.datagsm.common.domain.student.entity.constant.Sex
import team.themoment.datagsm.common.domain.student.repository.StudentJpaRepository
import team.themoment.datagsm.web.domain.project.service.impl.QueryProjectDeletionRequestServiceImpl
import team.themoment.sdk.exception.ExpectedException
import java.util.Optional

class QueryProjectDeletionRequestServiceTest :
    DescribeSpec({
        val requestRepository = mockk<ProjectDeletionRequestJpaRepository>()
        val studentRepository = mockk<StudentJpaRepository>()
        val service = QueryProjectDeletionRequestServiceImpl(requestRepository, studentRepository)
        val requester = ParticipantInfoDto(11L, "신청자", "s24011@gsm.hs.kr", 2111, Major.SW_DEVELOPMENT, Sex.MAN)

        fun request(
            requestId: Long,
            requestedById: Long,
        ): ProjectDeletionRequestJpaEntity =
            spyk(ProjectDeletionRequestJpaEntity(requestId, "프로젝트", requestedById)).also {
                every { it.id } returns requestId
            }

        beforeEach { clearMocks(requestRepository, studentRepository) }

        describe("QueryProjectDeletionRequestService 클래스의") {
            describe("execute 메서드는") {
                it("신청자를 중복 없이 한 번에 조회하고 삭제된 학생은 null로 반환한다") {
                    // Given
                    every {
                        requestRepository.findAllByRequestStatus(ProjectRequestStatus.PENDING, any())
                    } returns PageImpl(listOf(request(3L, 11L), request(2L, 12L), request(1L, 11L)))
                    every { studentRepository.findParticipantInfosByIdIn(listOf(11L, 12L)) } returns listOf(requester)

                    // When
                    val result = service.execute(QueryProjectEditRequestReqDto())

                    // Then
                    result.totalElements shouldBe 3L
                    result.requests.map { it.requestedBy } shouldBe listOf(requester, null, requester)
                    result.requests.map { it.requestedById } shouldBe listOf(11L, 12L, 11L)
                    verify(exactly = 1) { studentRepository.findParticipantInfosByIdIn(any()) }
                }

                it("신청이 없으면 학생을 조회하지 않는다") {
                    // Given
                    every { requestRepository.findAll(any<Pageable>()) } returns PageImpl(emptyList())

                    // When
                    val result = service.execute(QueryProjectEditRequestReqDto(requestStatus = null))

                    // Then
                    result.requests shouldBe emptyList()
                    verify { studentRepository wasNot Called }
                }
            }

            describe("executeById 메서드는") {
                it("신청자 정보를 함께 반환한다") {
                    // Given
                    every { requestRepository.findById(1L) } returns Optional.of(request(1L, 11L))
                    every { studentRepository.findParticipantInfosByIdIn(listOf(11L)) } returns listOf(requester)

                    // When
                    val result = service.executeById(1L)

                    // Then
                    result.requestedBy shouldBe requester
                }

                it("신청자의 학생 정보가 삭제되었으면 null을 반환한다") {
                    // Given
                    every { requestRepository.findById(1L) } returns Optional.of(request(1L, 11L))
                    every { studentRepository.findParticipantInfosByIdIn(listOf(11L)) } returns emptyList()

                    // When
                    val result = service.executeById(1L)

                    // Then
                    result.requestedById shouldBe 11L
                    result.requestedBy shouldBe null
                }

                it("신청이 없으면 404 예외를 던진다") {
                    // Given
                    every { requestRepository.findById(1L) } returns Optional.empty()

                    // When
                    val exception = shouldThrow<ExpectedException> { service.executeById(1L) }

                    // Then
                    exception.statusCode shouldBe HttpStatus.NOT_FOUND
                }
            }
        }
    })
