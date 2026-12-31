package team.themoment.datagsm.web.domain.project.service

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import io.mockk.Called
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.spyk
import io.mockk.verify
import io.mockk.verifyOrder
import org.springframework.context.ApplicationEventPublisher
import org.springframework.http.HttpStatus
import team.themoment.datagsm.common.domain.project.dto.request.TransferProjectDeletionPermissionReqDto
import team.themoment.datagsm.common.domain.project.entity.ProjectDeletionRequestJpaEntity
import team.themoment.datagsm.common.domain.project.entity.ProjectJpaEntity
import team.themoment.datagsm.common.domain.project.entity.constant.ProjectRequestStatus
import team.themoment.datagsm.common.domain.project.repository.ProjectDeletionRequestJpaRepository
import team.themoment.datagsm.common.domain.project.repository.ProjectJpaRepository
import team.themoment.datagsm.common.domain.student.dto.internal.ParticipantInfoDto
import team.themoment.datagsm.common.domain.student.entity.StudentJpaEntity
import team.themoment.datagsm.common.domain.student.entity.StudentNumber
import team.themoment.datagsm.common.domain.student.entity.constant.Major
import team.themoment.datagsm.common.domain.student.entity.constant.Sex
import team.themoment.datagsm.common.global.common.discord.request.AdminReviewRequested
import team.themoment.datagsm.web.domain.project.mapper.ProjectEditRequestMapper
import team.themoment.datagsm.web.domain.project.service.impl.ApplyProjectDeletionServiceImpl
import team.themoment.datagsm.web.domain.project.service.impl.TransferProjectDeletionPermissionServiceImpl
import team.themoment.datagsm.web.global.security.provider.CurrentUserProvider
import team.themoment.sdk.exception.ExpectedException

class ApplyProjectDeletionServiceTest :
    DescribeSpec({
        val projectRepository = mockk<ProjectJpaRepository>()
        val requestRepository = mockk<ProjectDeletionRequestJpaRepository>()
        val currentUserProvider = mockk<CurrentUserProvider>()
        val eventPublisher = mockk<ApplicationEventPublisher>(relaxUnitFun = true)
        val service =
            ApplyProjectDeletionServiceImpl(
                projectRepository,
                requestRepository,
                ProjectEditRequestMapper(mockk()),
                currentUserProvider,
                eventPublisher,
            )
        val transferService = TransferProjectDeletionPermissionServiceImpl(projectRepository, requestRepository, currentUserProvider)

        val owner =
            StudentJpaEntity().apply {
                id = 11L
                name = "최초 신청자"
                email = "s24011@gsm.hs.kr"
                studentNumber = StudentNumber(2, 1, 11)
                major = Major.SW_DEVELOPMENT
                sex = Sex.MAN
            }
        val participant =
            StudentJpaEntity().apply {
                id = 12L
                name = "프로젝트 참여자"
                email = "s24012@gsm.hs.kr"
                sex = Sex.WOMAN
            }
        val project =
            ProjectJpaEntity().apply {
                id = 1L
                name = "테스트 프로젝트"
                deploymentUrl = "https://project.example"
                repositories = mutableSetOf("https://github.com/example/project")
                appliedBy = owner
                participants = mutableSetOf(participant)
            }

        beforeEach {
            clearMocks(projectRepository, requestRepository, currentUserProvider, eventPublisher)
            project.delegatedDeletionRequesterId = null
            project.participants = mutableSetOf(participant)
            every { currentUserProvider.getCurrentStudent() } returns owner
            every { projectRepository.findByIdForUpdate(1L) } returns project
        }

        describe("ApplyProjectDeletionService 클래스의") {
            describe("execute 메서드는") {
                it("최초 신청자의 요청을 대기 상태로 저장하고 프로젝트를 유지한다") {
                    // Given
                    val savedRequest = slot<ProjectDeletionRequestJpaEntity>()
                    every { requestRepository.existsByPendingProjectId(1L) } returns false
                    every { requestRepository.save(capture(savedRequest)) } answers {
                        spyk(firstArg<ProjectDeletionRequestJpaEntity>()).also {
                            every { it.id } returns 21L
                        }
                    }

                    // When
                    val result = service.execute(1L)

                    // Then
                    result.id shouldBe 21L
                    verify(exactly = 1) {
                        eventPublisher.publishEvent(
                            AdminReviewRequested.Project(
                                AdminReviewRequested.Project.Type.DELETION,
                                owner.name,
                                project.name,
                                "https://project.example",
                                listOf("https://github.com/example/project"),
                            ),
                        )
                    }
                    result.projectId shouldBe 1L
                    result.projectName shouldBe project.name
                    result.requestedById shouldBe owner.id
                    result.requestedBy shouldBe
                        ParticipantInfoDto(11L, "최초 신청자", "s24011@gsm.hs.kr", 2111, Major.SW_DEVELOPMENT, Sex.MAN)
                    result.requestStatus shouldBe ProjectRequestStatus.PENDING
                    savedRequest.captured.pendingProjectId shouldBe 1L
                    verify(exactly = 0) { projectRepository.delete(any()) }
                }

                it("참여자가 신청하면 접근을 거부한다") {
                    // Given
                    every { currentUserProvider.getCurrentStudent() } returns participant

                    // When
                    val exception = shouldThrow<ExpectedException> { service.execute(1L) }

                    // Then
                    exception.statusCode shouldBe HttpStatus.FORBIDDEN
                    verify { requestRepository wasNot Called }
                }

                it("프로젝트가 없으면 신청을 저장하지 않는다") {
                    // Given
                    every { projectRepository.findByIdForUpdate(1L) } returns null

                    // When
                    val exception = shouldThrow<ExpectedException> { service.execute(1L) }

                    // Then
                    exception.statusCode shouldBe HttpStatus.NOT_FOUND
                    verify { requestRepository wasNot Called }
                }

                it("대기 중인 신청이 있으면 중복 신청을 거부한다") {
                    // Given
                    every { requestRepository.existsByPendingProjectId(1L) } returns true

                    // When
                    val exception = shouldThrow<ExpectedException> { service.execute(1L) }

                    // Then
                    exception.statusCode shouldBe HttpStatus.CONFLICT
                    verifyOrder {
                        projectRepository.findByIdForUpdate(1L)
                        currentUserProvider.getCurrentStudent()
                        requestRepository.existsByPendingProjectId(1L)
                    }
                    verify(exactly = 0) { requestRepository.save(any()) }
                }
            }
        }

        describe("TransferProjectDeletionPermissionService 클래스의") {
            describe("execute 메서드는") {
                it("삭제 신청 권한을 참여자에게 넘기고 기존 보유자의 신청을 거부한다") {
                    // Given
                    val reqDto = TransferProjectDeletionPermissionReqDto(12L)
                    every { requestRepository.existsByPendingProjectId(1L) } returns false
                    every { requestRepository.save(any()) } answers {
                        spyk(firstArg<ProjectDeletionRequestJpaEntity>()).also {
                            every { it.id } returns 21L
                        }
                    }

                    // When
                    transferService.execute(1L, reqDto)

                    // Then
                    project.appliedBy shouldBe owner
                    project.deletionRequestHolderId shouldBe 12L
                    shouldThrow<ExpectedException> { service.execute(1L) }.statusCode shouldBe HttpStatus.FORBIDDEN
                    every { currentUserProvider.getCurrentStudent() } returns participant
                    service.execute(1L).requestedById shouldBe 12L
                }

                it("양도받은 참여자가 제외된 후 다시 참여해도 최초 등록자가 권한을 유지한다") {
                    // Given
                    project.delegatedDeletionRequesterId = 12L

                    // When
                    project.participants = mutableSetOf()
                    project.participants = mutableSetOf(participant)

                    // Then
                    project.deletionRequestHolderId shouldBe 11L
                    project.delegatedDeletionRequesterId shouldBe null
                }

                it("참여자 목록에 없는 최초 등록자에게 권한을 반환한다") {
                    // Given
                    project.delegatedDeletionRequesterId = 12L
                    every { currentUserProvider.getCurrentStudent() } returns participant
                    every { requestRepository.existsByPendingProjectId(1L) } returns false

                    // When
                    transferService.execute(1L, TransferProjectDeletionPermissionReqDto(11L))

                    // Then
                    project.deletionRequestHolderId shouldBe 11L
                    project.delegatedDeletionRequesterId shouldBe null
                }

                it("양도 권한이 없는 참여자의 요청을 거부한다") {
                    // Given
                    every { currentUserProvider.getCurrentStudent() } returns participant

                    // When
                    val exception =
                        shouldThrow<ExpectedException> {
                            transferService.execute(1L, TransferProjectDeletionPermissionReqDto(11L))
                        }

                    // Then
                    exception.statusCode shouldBe HttpStatus.FORBIDDEN
                    project.deletionRequestHolderId shouldBe 11L
                }

                it("프로젝트에 참여하지 않은 학생에게 양도할 수 없다") {
                    // Given
                    val reqDto = TransferProjectDeletionPermissionReqDto(13L)

                    // When
                    val exception = shouldThrow<ExpectedException> { transferService.execute(1L, reqDto) }

                    // Then
                    exception.statusCode shouldBe HttpStatus.BAD_REQUEST
                    project.deletionRequestHolderId shouldBe 11L
                }

                it("대기 중인 삭제 신청이 있으면 양도를 거부한다") {
                    // Given
                    val reqDto = TransferProjectDeletionPermissionReqDto(12L)
                    every { requestRepository.existsByPendingProjectId(1L) } returns true

                    // When
                    val exception = shouldThrow<ExpectedException> { transferService.execute(1L, reqDto) }

                    // Then
                    exception.statusCode shouldBe HttpStatus.CONFLICT
                    verifyOrder {
                        projectRepository.findByIdForUpdate(1L)
                        currentUserProvider.getCurrentStudent()
                        requestRepository.existsByPendingProjectId(1L)
                    }
                    project.deletionRequestHolderId shouldBe 11L
                }
            }
        }
    })
