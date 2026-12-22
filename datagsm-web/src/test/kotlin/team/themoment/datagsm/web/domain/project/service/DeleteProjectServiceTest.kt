package team.themoment.datagsm.web.domain.project.service

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.justRun
import io.mockk.mockk
import io.mockk.verify
import org.springframework.context.ApplicationEventPublisher
import org.springframework.http.HttpStatus
import team.themoment.datagsm.common.domain.club.entity.ClubJpaEntity
import team.themoment.datagsm.common.domain.club.entity.constant.ClubType
import team.themoment.datagsm.common.domain.event.dto.internal.EventDispatchRequested
import team.themoment.datagsm.common.domain.project.entity.ProjectJpaEntity
import team.themoment.datagsm.common.domain.project.entity.constant.ProjectStatus
import team.themoment.datagsm.common.domain.project.repository.ProjectDeletionRequestJpaRepository
import team.themoment.datagsm.common.domain.project.repository.ProjectEditRequestJpaRepository
import team.themoment.datagsm.common.domain.project.repository.ProjectJpaRepository
import team.themoment.datagsm.web.domain.project.service.impl.DeleteProjectServiceImpl
import team.themoment.sdk.exception.ExpectedException

class DeleteProjectServiceTest :
    DescribeSpec({

        val mockProjectRepository = mockk<ProjectJpaRepository>()
        val mockEditRequestRepository = mockk<ProjectEditRequestJpaRepository>()
        val mockDeletionRequestRepository = mockk<ProjectDeletionRequestJpaRepository>()
        val applicationEventPublisher = mockk<ApplicationEventPublisher>()

        val deleteProjectService =
            DeleteProjectServiceImpl(
                mockProjectRepository,
                mockEditRequestRepository,
                applicationEventPublisher,
                mockDeletionRequestRepository,
            )

        beforeEach {
            every { mockDeletionRequestRepository.findPendingRequestId(any()) } returns null
            justRun { applicationEventPublisher.publishEvent(any<EventDispatchRequested>()) }
            justRun { mockEditRequestRepository.deleteAllByOriginalProjectId(any()) }
        }

        afterEach {
            clearAllMocks()
        }

        describe("DeleteProjectService 클래스의") {
            describe("execute 메서드는") {
                it("대기 중인 삭제 신청이 있으면 프로젝트 직접 삭제를 거부한다") {
                    // Given
                    val project = ProjectJpaEntity().apply { id = 1L }
                    every { mockProjectRepository.findByIdForUpdate(1L) } returns project
                    every { mockDeletionRequestRepository.findPendingRequestId(1L) } returns 21L

                    // When
                    val exception = shouldThrow<ExpectedException> { deleteProjectService.execute(1L) }

                    // Then
                    exception.statusCode shouldBe HttpStatus.CONFLICT
                    verify(exactly = 0) { mockProjectRepository.delete(any()) }
                    verify(exactly = 0) { mockEditRequestRepository.deleteAllByOriginalProjectId(any()) }
                }

                context("존재하는 프로젝트 ID로 삭제 요청할 때") {
                    val projectId = 1L

                    val ownerClub =
                        ClubJpaEntity().apply {
                            id = 1L
                            name = "SW개발동아리"
                            type = ClubType.MAJOR_CLUB
                        }

                    val existingProject =
                        ProjectJpaEntity().apply {
                            this.id = projectId
                            name = "DataGSM 프로젝트"
                            description = "학교 데이터를 제공하는 API 서비스"
                            startYear = 2022
                            status = ProjectStatus.ACTIVE
                            this.club = ownerClub
                        }

                    beforeEach {
                        every { mockProjectRepository.findByIdForUpdate(projectId) } returns existingProject
                        every { mockProjectRepository.delete(existingProject) } returns Unit
                    }

                    it("프로젝트가 성공적으로 삭제되어야 한다") {
                        deleteProjectService.execute(projectId)

                        verify(exactly = 1) { mockProjectRepository.findByIdForUpdate(projectId) }
                        verify(exactly = 1) { mockProjectRepository.delete(existingProject) }
                    }

                    it("프로젝트를 참조하는 신청 이력이 함께 정리되어야 한다") {
                        deleteProjectService.execute(projectId)

                        verify(exactly = 1) { mockEditRequestRepository.deleteAllByOriginalProjectId(projectId) }
                    }

                    it("관리자가 대기 중인 삭제 신청을 승인하면 프로젝트를 삭제한다") {
                        // Given
                        val requestId = 21L
                        every { mockDeletionRequestRepository.findPendingRequestId(projectId) } returns requestId

                        // When
                        deleteProjectService.execute(projectId, requestId)

                        // Then
                        verify(exactly = 1) { mockProjectRepository.delete(existingProject) }
                    }
                }

                context("존재하지 않는 프로젝트 ID로 삭제 요청할 때") {
                    val projectId = 999L

                    beforeEach {
                        every { mockProjectRepository.findByIdForUpdate(projectId) } returns null
                    }

                    it("ExpectedException이 발생해야 한다") {
                        val exception =
                            shouldThrow<ExpectedException> {
                                deleteProjectService.execute(projectId)
                            }

                        exception.message shouldBe "프로젝트를 찾을 수 없습니다."

                        verify(exactly = 1) { mockProjectRepository.findByIdForUpdate(projectId) }
                        verify(exactly = 0) { mockProjectRepository.delete(any()) }
                    }
                }

                context("다양한 타입의 동아리 프로젝트를 삭제할 때") {
                    val projectId = 2L

                    val autonomousClub =
                        ClubJpaEntity().apply {
                            id = 2L
                            name = "자율동아리"
                            type = ClubType.AUTONOMOUS_CLUB
                        }

                    val autonomousProject =
                        ProjectJpaEntity().apply {
                            this.id = projectId
                            name = "자율동아리 프로젝트"
                            description = "자율 프로젝트"
                            startYear = 2022
                            status = ProjectStatus.ACTIVE
                            club = autonomousClub
                        }

                    beforeEach {
                        every { mockProjectRepository.findByIdForUpdate(projectId) } returns autonomousProject
                        every { mockProjectRepository.delete(autonomousProject) } returns Unit
                    }

                    it("자율동아리 프로젝트도 정상적으로 삭제되어야 한다") {
                        deleteProjectService.execute(projectId)

                        verify(exactly = 1) { mockProjectRepository.findByIdForUpdate(projectId) }
                        verify(exactly = 1) { mockProjectRepository.delete(autonomousProject) }
                    }
                }
            }
        }
    })
