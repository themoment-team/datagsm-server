package team.themoment.datagsm.web.domain.harness.service

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.springframework.http.HttpStatus
import team.themoment.datagsm.common.domain.project.repository.ProjectJpaRepository
import team.themoment.datagsm.web.domain.harness.service.impl.QueryHarnessSyncTargetServiceImpl
import team.themoment.datagsm.web.global.data.HarnessEnvironment
import team.themoment.sdk.exception.ExpectedException

class HarnessSyncTargetServiceTest :
    DescribeSpec({

        val token = "sync-token"

        lateinit var mockProjectJpaRepository: ProjectJpaRepository

        beforeEach {
            mockProjectJpaRepository = mockk<ProjectJpaRepository>()
        }

        fun service(configuredToken: String = token) =
            QueryHarnessSyncTargetServiceImpl(
                HarnessEnvironment(syncTargets = HarnessEnvironment.SyncTargets(token = configuredToken)),
                mockProjectJpaRepository,
            )

        describe("QueryHarnessSyncTargetService 클래스의") {
            describe("execute 메서드는") {
                context("토큰이 맞으면") {
                    it("GitHub 레포 주소만 소문자 owner/repo로 중복 없이 정렬해 반환해야 한다") {
                        every { mockProjectJpaRepository.findAllRepositoryUrls() } returns
                            listOf(
                                "https://github.com/themoment-team/datagsm-server",
                                "https://github.com/Acme/Web.git",
                                "github.com/acme/web/",
                                "https://github.com/acme/api/tree/main",
                                "https://gitlab.com/acme/api",
                            )

                        val result = service().execute(token)

                        result.repositories shouldContainExactly listOf("acme/web", "themoment-team/datagsm-server")
                        result.totalElements shouldBe 2
                    }
                }

                context("토큰이 없거나 다르면") {
                    it("401을 던지고 프로젝트를 조회하지 않아야 한다") {
                        listOf(null, "", "other-token").forEach { requested ->
                            val exception = shouldThrow<ExpectedException> { service().execute(requested) }

                            exception.statusCode shouldBe HttpStatus.UNAUTHORIZED
                        }
                        verify(exactly = 0) { mockProjectJpaRepository.findAllRepositoryUrls() }
                    }
                }

                context("서버에 토큰이 설정되지 않았으면") {
                    it("빈 토큰 요청도 통과시키지 않고 503을 던져야 한다") {
                        val exception = shouldThrow<ExpectedException> { service(configuredToken = "").execute("") }

                        exception.statusCode shouldBe HttpStatus.SERVICE_UNAVAILABLE
                        verify(exactly = 0) { mockProjectJpaRepository.findAllRepositoryUrls() }
                    }
                }
            }
        }
    })
