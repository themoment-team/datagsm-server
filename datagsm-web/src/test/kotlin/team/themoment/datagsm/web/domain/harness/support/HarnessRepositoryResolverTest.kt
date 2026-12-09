package team.themoment.datagsm.web.domain.harness.support

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.springframework.http.HttpStatus
import team.themoment.datagsm.common.domain.harness.dto.response.HarnessProjectResDto
import team.themoment.datagsm.common.domain.project.entity.ProjectJpaEntity
import team.themoment.datagsm.common.domain.project.repository.ProjectJpaRepository
import team.themoment.datagsm.common.domain.student.entity.StudentJpaEntity
import team.themoment.datagsm.web.domain.harness.dto.internal.GithubRepositoryRef
import team.themoment.datagsm.web.global.security.provider.CurrentUserProvider
import team.themoment.sdk.exception.ExpectedException

class HarnessRepositoryResolverTest :
    DescribeSpec({

        lateinit var mockProjectJpaRepository: ProjectJpaRepository
        lateinit var mockCurrentUserProvider: CurrentUserProvider
        lateinit var resolver: HarnessRepositoryResolver

        fun project(
            id: Long,
            name: String,
            vararg urls: String,
        ) = ProjectJpaEntity().apply {
            this.id = id
            this.name = name
            repositories = urls.toMutableSet()
        }

        beforeEach {
            mockProjectJpaRepository = mockk<ProjectJpaRepository>()
            mockCurrentUserProvider = mockk<CurrentUserProvider>()
            resolver = HarnessRepositoryResolver(mockProjectJpaRepository, mockCurrentUserProvider)
            every { mockCurrentUserProvider.getCurrentStudent() } returns StudentJpaEntity().apply { id = 10L }
            every { mockProjectJpaRepository.findAllByParticipantOrApplicant(10L) } returns
                listOf(
                    project(
                        2L,
                        "DataGSM 웹",
                        "https://github.com/themoment-team/datagsm-front",
                        "https://github.com/themoment-team/datagsm-server",
                    ),
                    project(1L, "DataGSM", "https://github.com/themoment-team/datagsm-server.git", "https://datagsm.kr"),
                    project(3L, "개인 프로젝트", "https://github.com/acme/api/tree/main"),
                    project(4L, "GitLab 프로젝트", " https://gitlab.com/acme/api ", "https://DataGSM.kr", ""),
                )
        }

        describe("HarnessRepositoryResolver 클래스의") {
            describe("findMyRepositories 메서드는") {
                context("내 프로젝트들에 GitHub 레포가 등록되어 있으면") {
                    it("올바른 레포만 한 번씩, 등록한 프로젝트와 함께 반환해야 한다") {
                        val result = resolver.findMyRepositories().github

                        result.map { it.repository.fullName } shouldContainExactly
                            listOf("themoment-team/datagsm-front", "themoment-team/datagsm-server")
                        result[1].projects shouldContainExactly
                            listOf(HarnessProjectResDto(1L, "DataGSM"), HarnessProjectResDto(2L, "DataGSM 웹"))
                    }
                }

                context("GitHub 레포 형식이 아닌 주소가 등록되어 있으면") {
                    it("빈 값은 빼고 대소문자만 다른 주소는 한 번만, 등록한 프로젝트와 함께 반환해야 한다") {
                        val result = resolver.findMyRepositories().unsupported

                        result.map { it.url } shouldContainExactly
                            listOf("https://datagsm.kr", "https://github.com/acme/api/tree/main", "https://gitlab.com/acme/api")
                        result[0].projects shouldContainExactly
                            listOf(HarnessProjectResDto(1L, "DataGSM"), HarnessProjectResDto(4L, "GitLab 프로젝트"))
                    }
                }

                context("지원하는 레포에 하위 경로를 붙인 주소가 함께 등록되어 있으면") {
                    it("지원 안 함으로 따로 넣지 않고 그 레포를 등록한 프로젝트로 합쳐야 한다") {
                        every { mockProjectJpaRepository.findAllByParticipantOrApplicant(10L) } returns
                            listOf(
                                project(5L, "하위 경로", "https://github.com/acme/api/tree/main"),
                                project(1L, "원래 주소", "https://github.com/acme/api"),
                            )

                        val result = resolver.findMyRepositories()

                        result.unsupported shouldBe emptyList()
                        result.github.single().projects shouldContainExactly
                            listOf(HarnessProjectResDto(1L, "원래 주소"), HarnessProjectResDto(5L, "하위 경로"))
                    }
                }

                context("http(s) 주소가 아닌 값이 등록되어 있으면") {
                    it("링크로 보여줄 수 없으므로 목록에서 빼야 한다") {
                        every { mockProjectJpaRepository.findAllByParticipantOrApplicant(10L) } returns
                            listOf(project(1L, "프로젝트", "javascript:alert(1)", "gitlab.com/acme/api", "https://gitlab.com/acme/api"))

                        val result = resolver.findMyRepositories().unsupported

                        result.map { it.url } shouldContainExactly listOf("https://gitlab.com/acme/api")
                    }
                }
            }

            describe("requireMyRepository 메서드는") {
                context("내 프로젝트에 등록된 레포면") {
                    it("대소문자와 관계없이 등록된 레포를 반환해야 한다") {
                        val result = resolver.requireMyRepository("TheMoment-Team", "DataGSM-Server")

                        result shouldBe GithubRepositoryRef("themoment-team", "datagsm-server")
                    }
                }

                context("내 프로젝트에 등록되지 않은 레포면") {
                    it("권한 없음 오류를 던져야 한다") {
                        val exception = shouldThrow<ExpectedException> { resolver.requireMyRepository("acme", "api") }

                        exception.statusCode shouldBe HttpStatus.FORBIDDEN
                    }
                }
            }
        }
    })
