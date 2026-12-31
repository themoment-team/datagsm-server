package team.themoment.datagsm.web.domain.project.service

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.mockk.Called
import io.mockk.Runs
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.spyk
import io.mockk.verify
import org.springframework.http.HttpStatus
import team.themoment.datagsm.common.domain.project.dto.request.RejectProjectRequestReqDto
import team.themoment.datagsm.common.domain.project.entity.ProjectDeletionRequestJpaEntity
import team.themoment.datagsm.common.domain.project.entity.constant.ProjectRequestStatus
import team.themoment.datagsm.common.domain.project.repository.ProjectDeletionRequestJpaRepository
import team.themoment.datagsm.common.domain.student.dto.internal.ParticipantInfoDto
import team.themoment.datagsm.common.domain.student.entity.constant.Major
import team.themoment.datagsm.common.domain.student.entity.constant.Sex
import team.themoment.datagsm.common.domain.student.repository.StudentJpaRepository
import team.themoment.datagsm.web.domain.project.service.impl.ReviewProjectDeletionRequestServiceImpl
import team.themoment.sdk.exception.ExpectedException

class ReviewProjectDeletionRequestServiceTest :
    DescribeSpec({
        val requestRepository = mockk<ProjectDeletionRequestJpaRepository>()
        val deleteProjectService = mockk<DeleteProjectService>()
        val studentRepository = mockk<StudentJpaRepository>()
        val service = ReviewProjectDeletionRequestServiceImpl(requestRepository, deleteProjectService, studentRepository)
        val requester = ParticipantInfoDto(11L, "신청자", "s24011@gsm.hs.kr", 2111, Major.SW_DEVELOPMENT, Sex.MAN)
        lateinit var request: ProjectDeletionRequestJpaEntity
        val rejectReq = RejectProjectRequestReqDto("유지 중인 프로젝트입니다.")

        beforeEach {
            clearMocks(requestRepository, deleteProjectService, studentRepository)
            every { studentRepository.findParticipantInfosByIdIn(listOf(11L)) } returns listOf(requester)
            request = spyk(ProjectDeletionRequestJpaEntity(1L, "테스트 프로젝트", 11L))
            every { request.id } returns 21L
            every { requestRepository.findByIdForUpdate(21L) } returns request
        }

        describe("ReviewProjectDeletionRequestService 클래스의") {
            describe("accept 메서드는") {
                it("프로젝트를 삭제하고 신청에 승인 이력을 남긴다") {
                    // Given
                    every { deleteProjectService.execute(1L, 21L) } just Runs

                    // When
                    val result = service.accept(21L)

                    // Then
                    verify(exactly = 1) { deleteProjectService.execute(1L, 21L) }
                    result.projectId shouldBe 1L
                    result.requestedBy shouldBe requester
                    result.requestStatus shouldBe ProjectRequestStatus.ACCEPTED
                    result.processedAt.shouldNotBeNull()
                    request.pendingProjectId shouldBe null
                    verify(exactly = 0) { requestRepository.delete(any()) }
                }

                it("삭제에 실패하면 대기 상태를 유지한다") {
                    // Given
                    every { deleteProjectService.execute(1L, 21L) } throws
                        ExpectedException("프로젝트를 찾을 수 없습니다.", HttpStatus.NOT_FOUND)

                    // When
                    val exception = shouldThrow<ExpectedException> { service.accept(21L) }

                    // Then
                    exception.statusCode shouldBe HttpStatus.NOT_FOUND
                    request.requestStatus shouldBe ProjectRequestStatus.PENDING
                    request.pendingProjectId shouldBe 1L
                }

                it("이미 처리된 신청의 재승인을 거부한다") {
                    // Given
                    request.reject(rejectReq.reason)

                    // When
                    val exception = shouldThrow<ExpectedException> { service.accept(21L) }

                    // Then
                    exception.statusCode shouldBe HttpStatus.CONFLICT
                    verify { deleteProjectService wasNot Called }
                }
            }

            describe("reject 메서드는") {
                it("거절 사유를 기록하고 대상 프로젝트를 유지한다") {
                    // Given
                    val reason = rejectReq.reason

                    // When
                    val result = service.reject(21L, rejectReq)

                    // Then
                    result.requestStatus shouldBe ProjectRequestStatus.REJECTED
                    result.rejectReason shouldBe reason
                    result.requestedBy shouldBe requester
                    result.processedAt.shouldNotBeNull()
                    request.pendingProjectId shouldBe null
                    verify { deleteProjectService wasNot Called }
                }
            }
        }
    })
