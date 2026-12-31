package team.themoment.datagsm.web.domain.project.service

import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.springframework.data.domain.PageImpl
import org.springframework.data.domain.PageRequest
import team.themoment.datagsm.common.domain.project.dto.internal.ProjectReviewRequestSummaryDto
import team.themoment.datagsm.common.domain.project.dto.request.QueryProjectReviewRequestReqDto
import team.themoment.datagsm.common.domain.project.dto.response.ProjectReviewRequestResDto
import team.themoment.datagsm.common.domain.project.entity.constant.ProjectRequestStatus
import team.themoment.datagsm.common.domain.project.entity.constant.ProjectReviewRequestType
import team.themoment.datagsm.common.domain.project.repository.custom.ProjectReviewRequestQueryRepository
import team.themoment.datagsm.common.domain.student.dto.internal.ParticipantInfoDto
import team.themoment.datagsm.common.domain.student.entity.constant.Major
import team.themoment.datagsm.common.domain.student.entity.constant.Sex
import team.themoment.datagsm.web.domain.project.service.impl.QueryProjectReviewRequestServiceImpl
import team.themoment.datagsm.web.global.storage.ProjectIconStorage
import java.time.LocalDateTime

class QueryProjectReviewRequestServiceTest :
    DescribeSpec({
        val repository = mockk<ProjectReviewRequestQueryRepository>()
        val iconStorage = mockk<ProjectIconStorage>()
        val service = QueryProjectReviewRequestServiceImpl(repository, iconStorage)

        beforeEach { clearMocks(repository, iconStorage) }

        describe("QueryProjectReviewRequestService 클래스의") {
            describe("execute 메서드는") {
                it("조회 조건을 전달하고 아이콘 키를 URL로 바꿔 반환한다") {
                    // Given
                    val requestedAt = LocalDateTime.of(2026, 12, 1, 9, 0)
                    val requester = ParticipantInfoDto(11L, "신청자", "s24011@gsm.hs.kr", 2111, Major.SW_DEVELOPMENT, Sex.MAN)
                    val summary =
                        ProjectReviewRequestSummaryDto(
                            3L,
                            ProjectReviewRequestType.DELETION,
                            "급식 알리미",
                            "icons/a.png",
                            requester,
                            requestedAt,
                            ProjectRequestStatus.REJECTED,
                        )
                    val pageable = PageRequest.of(1, 2)
                    every {
                        repository.searchReviewRequestWithPaging(
                            ProjectRequestStatus.REJECTED,
                            ProjectReviewRequestType.DELETION,
                            "급식",
                            pageable,
                        )
                    } returns PageImpl(listOf(summary), pageable, 3L)
                    every { iconStorage.toIconUrl("icons/a.png") } returns "https://cdn.example/icons/a.png"

                    // When
                    val result =
                        service.execute(
                            QueryProjectReviewRequestReqDto(
                                requestStatus = ProjectRequestStatus.REJECTED,
                                type = ProjectReviewRequestType.DELETION,
                                projectName = " 급식 ",
                                page = 1,
                                size = 2,
                            ),
                        )

                    // Then
                    result.totalPages shouldBe 2
                    result.totalElements shouldBe 3L
                    result.requests shouldBe
                        listOf(
                            ProjectReviewRequestResDto(
                                3L,
                                ProjectReviewRequestType.DELETION,
                                "급식 알리미",
                                "https://cdn.example/icons/a.png",
                                requester,
                                requestedAt,
                                ProjectRequestStatus.REJECTED,
                            ),
                        )
                }

                it("조건이 없으면 대기 중인 모든 종류를 조회하고 공백 검색어는 무시한다") {
                    // Given
                    every { repository.searchReviewRequestWithPaging(any(), any(), any(), any()) } returns PageImpl(emptyList())

                    // When
                    service.execute(QueryProjectReviewRequestReqDto(projectName = "  "))

                    // Then
                    verify(exactly = 1) {
                        repository.searchReviewRequestWithPaging(ProjectRequestStatus.PENDING, null, null, PageRequest.of(0, 100))
                    }
                }
            }
        }
    })
