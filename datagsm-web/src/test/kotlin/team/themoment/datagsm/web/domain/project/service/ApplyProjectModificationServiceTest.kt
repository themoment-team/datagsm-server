package team.themoment.datagsm.web.domain.project.service

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.springframework.context.ApplicationEventPublisher
import team.themoment.datagsm.common.domain.club.repository.ClubJpaRepository
import team.themoment.datagsm.common.domain.project.dto.request.ApplyProjectReqDto
import team.themoment.datagsm.common.domain.project.entity.ProjectEditRequestJpaEntity
import team.themoment.datagsm.common.domain.project.entity.ProjectJpaEntity
import team.themoment.datagsm.common.domain.project.entity.constant.ProjectCategory
import team.themoment.datagsm.common.domain.project.entity.constant.ProjectRequestStatus
import team.themoment.datagsm.common.domain.project.entity.constant.ProjectStatus
import team.themoment.datagsm.common.domain.project.repository.ProjectEditRequestJpaRepository
import team.themoment.datagsm.common.domain.project.repository.ProjectJpaRepository
import team.themoment.datagsm.common.domain.student.entity.StudentJpaEntity
import team.themoment.datagsm.common.domain.student.entity.constant.Sex
import team.themoment.datagsm.common.domain.student.repository.StudentJpaRepository
import team.themoment.datagsm.common.global.common.discord.request.AdminReviewRequested
import team.themoment.datagsm.web.domain.project.mapper.ProjectApplicationAssembler
import team.themoment.datagsm.web.domain.project.mapper.ProjectEditRequestMapper
import team.themoment.datagsm.web.domain.project.service.impl.ApplyProjectModificationServiceImpl
import team.themoment.datagsm.web.global.security.provider.CurrentUserProvider
import team.themoment.datagsm.web.global.storage.ProjectIconStorage
import team.themoment.sdk.exception.ExpectedException
import java.time.LocalDateTime
import java.util.Optional

class ApplyProjectModificationServiceTest :
    DescribeSpec({

        val mockProjectRepository = mockk<ProjectJpaRepository>()
        val mockEditRequestRepository = mockk<ProjectEditRequestJpaRepository>()
        val mockClubRepository = mockk<ClubJpaRepository>()
        val mockStudentRepository = mockk<StudentJpaRepository>()
        val mockIconStorage = mockk<ProjectIconStorage>()
        val mockCurrentUserProvider = mockk<CurrentUserProvider>()
        val eventPublisher = mockk<ApplicationEventPublisher>(relaxUnitFun = true)

        val assembler = ProjectApplicationAssembler(mockClubRepository, mockStudentRepository, mockIconStorage)
        val mapper = ProjectEditRequestMapper(mockIconStorage)

        val applyProjectModificationService =
            ApplyProjectModificationServiceImpl(
                mockProjectRepository,
                mockEditRequestRepository,
                assembler,
                mapper,
                mockCurrentUserProvider,
                eventPublisher,
            )

        val projectId = 1L

        val owner =
            StudentJpaEntity().apply {
                id = 1L
                name = "홍길동"
                email = "s24080@gsm.hs.kr"
                sex = Sex.MAN
            }

        val participant =
            StudentJpaEntity().apply {
                id = 2L
                name = "김철수"
                email = "s24081@gsm.hs.kr"
                sex = Sex.MAN
            }

        val stranger =
            StudentJpaEntity().apply {
                id = 3L
                name = "이영희"
                email = "s24082@gsm.hs.kr"
                sex = Sex.WOMAN
            }

        val reqDto =
            ApplyProjectReqDto(
                name = "수정된 프로젝트",
                description = "수정된 설명",
                startYear = 2024,
            )

        lateinit var existingProject: ProjectJpaEntity

        beforeEach {
            existingProject =
                ProjectJpaEntity().apply {
                    id = projectId
                    name = "DataGSM 프로젝트"
                    description = "학교 데이터를 제공하는 API 서비스"
                    startYear = 2022
                    status = ProjectStatus.ACTIVE
                    appliedBy = owner
                    participants = mutableSetOf(participant)
                }

            every { mockIconStorage.validateIconKey(any()) } answers { firstArg() }
            every { mockIconStorage.toIconUrl(any()) } returns null
            every { mockIconStorage.resolveIconKeyForUpdate(any(), any()) } answers {
                val requested = firstArg<String?>()
                when {
                    requested == null -> secondArg()
                    requested.isBlank() -> null
                    else -> requested
                }
            }
            every { mockProjectRepository.findById(projectId) } returns Optional.of(existingProject)
            every { mockEditRequestRepository.save(any<ProjectEditRequestJpaEntity>()) } answers {
                firstArg<ProjectEditRequestJpaEntity>().apply { if (id == null) id = 100L }
            }
        }

        afterEach {
            clearAllMocks()
        }

        describe("ApplyProjectModificationService 클래스의") {
            describe("execute 메서드는") {

                context("최초 신청자가 수정 신청할 때") {
                    beforeEach {
                        every { mockCurrentUserProvider.getCurrentStudent() } returns owner
                        every {
                            mockEditRequestRepository.findByOriginalProjectId(projectId)
                        } returns Optional.empty()
                    }

                    it("원본 프로젝트를 가리키는 PENDING 신청이 생성되어야 한다") {
                        val captured = slot<ProjectEditRequestJpaEntity>()

                        val result = applyProjectModificationService.execute(projectId, reqDto)

                        verify(exactly = 1) { mockEditRequestRepository.save(capture(captured)) }
                        captured.captured.originalProject shouldBe existingProject
                        captured.captured.requestStatus shouldBe ProjectRequestStatus.PENDING
                        captured.captured.name shouldBe "수정된 프로젝트"

                        result.originalProjectId shouldBe projectId
                        verify(exactly = 1) {
                            eventPublisher.publishEvent(
                                AdminReviewRequested.Project(
                                    AdminReviewRequested.Project.Type.MODIFICATION,
                                    owner.name,
                                    reqDto.name,
                                    reqDto.deploymentUrl,
                                    reqDto.repositories,
                                ),
                            )
                        }
                    }

                    it("원본 프로젝트는 변경되지 않아야 한다") {
                        applyProjectModificationService.execute(projectId, reqDto)

                        existingProject.name shouldBe "DataGSM 프로젝트"
                        existingProject.startYear shouldBe 2022
                    }
                }

                context("참여자가 수정 신청할 때") {
                    beforeEach {
                        every { mockCurrentUserProvider.getCurrentStudent() } returns participant
                        every {
                            mockEditRequestRepository.findByOriginalProjectId(projectId)
                        } returns Optional.empty()
                    }

                    it("신청자와 동일한 권한으로 수정 신청이 저장되어야 한다") {
                        val result = applyProjectModificationService.execute(projectId, reqDto)

                        result.originalProjectId shouldBe projectId
                        result.requestedBy.id shouldBe participant.id
                    }
                }

                context("신청자도 참여자도 아닌 학생이 수정 신청할 때") {
                    beforeEach {
                        every { mockCurrentUserProvider.getCurrentStudent() } returns stranger
                    }

                    it("ExpectedException이 발생해야 한다") {
                        val exception =
                            shouldThrow<ExpectedException> {
                                applyProjectModificationService.execute(projectId, reqDto)
                            }

                        exception.message shouldBe "해당 프로젝트를 수정할 권한이 없습니다."
                        verify(exactly = 0) { mockEditRequestRepository.save(any<ProjectEditRequestJpaEntity>()) }
                    }
                }

                context("신청 행이 없는 프로젝트를 처음 수정할 때") {
                    beforeEach {
                        existingProject.iconKey = "project-icons/3f2504e0-4f89-11d3-9a0c-0305e82c3301.png"
                        existingProject.deploymentUrl = "https://datagsm.kr"

                        every { mockCurrentUserProvider.getCurrentStudent() } returns owner
                        every {
                            mockEditRequestRepository.findByOriginalProjectId(projectId)
                        } returns Optional.empty()
                    }

                    it("원본 프로젝트의 아이콘과 배포 URL이 승계되어야 한다") {
                        val captured = slot<ProjectEditRequestJpaEntity>()

                        applyProjectModificationService.execute(projectId, reqDto)

                        verify(exactly = 1) { mockEditRequestRepository.save(capture(captured)) }
                        captured.captured.iconKey shouldBe
                            "project-icons/3f2504e0-4f89-11d3-9a0c-0305e82c3301.png"
                        captured.captured.deploymentUrl shouldBe "https://datagsm.kr"
                    }

                    it("빈 문자열을 보내면 삭제되어야 한다") {
                        val captured = slot<ProjectEditRequestJpaEntity>()

                        applyProjectModificationService.execute(
                            projectId,
                            reqDto.copy(iconKey = "", deploymentUrl = ""),
                        )

                        verify(exactly = 1) { mockEditRequestRepository.save(capture(captured)) }
                        captured.captured.iconKey shouldBe null
                        captured.captured.deploymentUrl shouldBe null
                    }
                }

                context("카테고리가 있는 프로젝트를 수정 신청할 때") {
                    beforeEach {
                        existingProject.categories = mutableSetOf(ProjectCategory.CLUB)

                        every { mockCurrentUserProvider.getCurrentStudent() } returns owner
                        every {
                            mockEditRequestRepository.findByOriginalProjectId(projectId)
                        } returns Optional.empty()
                    }

                    it("카테고리를 생략하면 원본 프로젝트의 카테고리가 승계되어야 한다") {
                        val captured = slot<ProjectEditRequestJpaEntity>()

                        val result = applyProjectModificationService.execute(projectId, reqDto)

                        verify(exactly = 1) { mockEditRequestRepository.save(capture(captured)) }
                        captured.captured.categories shouldBe setOf(ProjectCategory.CLUB)
                        result.categories shouldBe setOf(ProjectCategory.CLUB)
                    }

                    it("카테고리를 보내면 교체되어야 한다") {
                        val captured = slot<ProjectEditRequestJpaEntity>()

                        applyProjectModificationService.execute(
                            projectId,
                            reqDto.copy(categories = setOf(ProjectCategory.IDEA_FESTIVAL)),
                        )

                        verify(exactly = 1) { mockEditRequestRepository.save(capture(captured)) }
                        captured.captured.categories shouldBe setOf(ProjectCategory.IDEA_FESTIVAL)
                        existingProject.categories shouldBe setOf(ProjectCategory.CLUB)
                    }
                }

                context("신청 행이 이미 있는 상태에서 아이콘 없이 수정할 때") {
                    lateinit var previousRequest: ProjectEditRequestJpaEntity

                    beforeEach {
                        // 어드민이 원본을 직접 바꾼 뒤라 신청 행에는 과거 값이 남아 있는 상황
                        existingProject.iconKey = "project-icons/aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee.png"
                        existingProject.deploymentUrl = "https://current.datagsm.kr"

                        previousRequest =
                            ProjectEditRequestJpaEntity().apply {
                                id = 61L
                                originalProject = existingProject
                                requestedBy = owner
                                name = "이전 수정안"
                                description = "이전 설명"
                                startYear = 2023
                                iconKey = "project-icons/11111111-1111-1111-1111-111111111111.png"
                                deploymentUrl = "https://stale.datagsm.kr"
                                requestStatus = ProjectRequestStatus.PENDING
                            }

                        every { mockCurrentUserProvider.getCurrentStudent() } returns owner
                        every {
                            mockEditRequestRepository.findByOriginalProjectId(projectId)
                        } returns Optional.of(previousRequest)
                    }

                    it("신청 행의 과거 값이 아니라 원본 프로젝트의 현재 값을 따라야 한다") {
                        applyProjectModificationService.execute(projectId, reqDto)

                        previousRequest.name shouldBe "수정된 프로젝트"
                        previousRequest.iconKey shouldBe "project-icons/aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee.png"
                        previousRequest.deploymentUrl shouldBe "https://current.datagsm.kr"
                    }

                    it("새 아이콘을 보내면 교체되어야 한다") {
                        val newIconKey = "project-icons/11111111-2222-3333-4444-555555555555.webp"

                        applyProjectModificationService.execute(
                            projectId,
                            reqDto.copy(iconKey = newIconKey, deploymentUrl = "https://new.datagsm.kr"),
                        )

                        previousRequest.iconKey shouldBe newIconKey
                        previousRequest.deploymentUrl shouldBe "https://new.datagsm.kr"
                    }
                }

                context("이미 대기 중인 수정 신청이 있을 때") {
                    val previousRequestedAt = LocalDateTime.now().minusDays(1)

                    lateinit var pendingRequest: ProjectEditRequestJpaEntity

                    beforeEach {
                        pendingRequest =
                            ProjectEditRequestJpaEntity().apply {
                                id = 55L
                                originalProject = existingProject
                                requestedBy = owner
                                name = "이전 수정안"
                                description = "이전 설명"
                                startYear = 2023
                                requestStatus = ProjectRequestStatus.PENDING
                                requestedAt = previousRequestedAt
                            }

                        every { mockCurrentUserProvider.getCurrentStudent() } returns participant
                        every {
                            mockEditRequestRepository.findByOriginalProjectId(projectId)
                        } returns Optional.of(pendingRequest)
                    }

                    it("새 신청을 만들지 않고 기존 신청을 최신 내용으로 덮어써야 한다") {
                        val result = applyProjectModificationService.execute(projectId, reqDto)

                        result.id shouldBe 55L
                        pendingRequest.name shouldBe "수정된 프로젝트"
                        pendingRequest.startYear shouldBe 2024
                        pendingRequest.requestedBy shouldBe participant
                        pendingRequest.requestedAt shouldNotBe previousRequestedAt
                    }
                }

                context("직전 수정 신청이 거절된 상태일 때") {
                    lateinit var rejectedRequest: ProjectEditRequestJpaEntity

                    beforeEach {
                        rejectedRequest =
                            ProjectEditRequestJpaEntity().apply {
                                id = 77L
                                originalProject = existingProject
                                requestedBy = owner
                                name = "거절된 수정안"
                                description = "거절된 설명"
                                startYear = 2023
                                requestStatus = ProjectRequestStatus.REJECTED
                                rejectReason = "설명이 부족합니다."
                                processedAt = LocalDateTime.now().minusDays(1)
                            }

                        every { mockCurrentUserProvider.getCurrentStudent() } returns owner
                        every {
                            mockEditRequestRepository.findByOriginalProjectId(projectId)
                        } returns Optional.of(rejectedRequest)
                    }

                    it("거절 건을 재사용해 PENDING으로 되돌리고 거절 정보를 비워야 한다") {
                        val result = applyProjectModificationService.execute(projectId, reqDto)

                        result.id shouldBe 77L
                        rejectedRequest.requestStatus shouldBe ProjectRequestStatus.PENDING
                        rejectedRequest.rejectReason shouldBe null
                        rejectedRequest.processedAt shouldBe null
                        rejectedRequest.name shouldBe "수정된 프로젝트"
                    }

                    it("새 신청 행을 만들지 않아야 한다") {
                        val captured = slot<ProjectEditRequestJpaEntity>()

                        applyProjectModificationService.execute(projectId, reqDto)

                        verify(exactly = 1) { mockEditRequestRepository.save(capture(captured)) }
                        captured.captured.id shouldBe 77L
                    }
                }

                context("직전 수정 신청이 승인된 상태일 때") {
                    lateinit var acceptedRequest: ProjectEditRequestJpaEntity

                    beforeEach {
                        acceptedRequest =
                            ProjectEditRequestJpaEntity().apply {
                                id = 88L
                                originalProject = existingProject
                                requestedBy = owner
                                name = "승인된 수정안"
                                description = "승인된 설명"
                                startYear = 2023
                                requestStatus = ProjectRequestStatus.ACCEPTED
                                processedAt = LocalDateTime.now().minusDays(1)
                            }

                        every { mockCurrentUserProvider.getCurrentStudent() } returns owner
                        every {
                            mockEditRequestRepository.findByOriginalProjectId(projectId)
                        } returns Optional.of(acceptedRequest)
                    }

                    it("승인 건을 재사용해 프로젝트당 한 행만 유지해야 한다") {
                        val captured = slot<ProjectEditRequestJpaEntity>()

                        val result = applyProjectModificationService.execute(projectId, reqDto)

                        verify(exactly = 1) { mockEditRequestRepository.save(capture(captured)) }
                        captured.captured.id shouldBe 88L
                        result.id shouldBe 88L
                        acceptedRequest.requestStatus shouldBe ProjectRequestStatus.PENDING
                        acceptedRequest.processedAt shouldBe null
                    }
                }

                context("존재하지 않는 프로젝트 ID로 수정 신청할 때") {
                    beforeEach {
                        every { mockCurrentUserProvider.getCurrentStudent() } returns owner
                        every { mockProjectRepository.findById(999L) } returns Optional.empty()
                    }

                    it("ExpectedException이 발생해야 한다") {
                        val exception =
                            shouldThrow<ExpectedException> {
                                applyProjectModificationService.execute(999L, reqDto)
                            }

                        exception.message shouldBe "프로젝트를 찾을 수 없습니다."
                    }
                }
            }
        }
    })
