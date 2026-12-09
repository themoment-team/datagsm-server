package team.themoment.datagsm.web.domain.harness.service

import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.springframework.http.HttpStatus
import team.themoment.datagsm.common.domain.harness.dto.response.HarnessProjectResDto
import team.themoment.datagsm.web.domain.harness.dto.internal.GithubRepositoryRef
import team.themoment.datagsm.web.domain.harness.dto.internal.MyHarnessRepositories
import team.themoment.datagsm.web.domain.harness.dto.internal.MyHarnessRepository
import team.themoment.datagsm.web.domain.harness.dto.internal.MyUnsupportedRepository
import team.themoment.datagsm.web.domain.harness.service.impl.QueryHarnessInstallUrlServiceImpl
import team.themoment.datagsm.web.domain.harness.service.impl.QueryHarnessRepositoryServiceImpl
import team.themoment.datagsm.web.domain.harness.support.HarnessGithubAccessor
import team.themoment.datagsm.web.domain.harness.support.HarnessRepositoryResolver
import team.themoment.datagsm.web.global.thirdparty.github.GithubApiClient
import team.themoment.datagsm.web.global.thirdparty.github.dto.GithubAccountApiResponse
import team.themoment.sdk.exception.ExpectedException

class HarnessRepositoryQueryServiceTest :
    DescribeSpec({

        val api = GithubRepositoryRef("acme", "api")
        val web = GithubRepositoryRef("acme", "web")

        lateinit var mockResolver: HarnessRepositoryResolver
        lateinit var mockAccessor: HarnessGithubAccessor
        lateinit var mockGithubApiClient: GithubApiClient

        beforeEach {
            mockResolver = mockk<HarnessRepositoryResolver>()
            mockAccessor = mockk<HarnessGithubAccessor>()
            mockGithubApiClient = mockk<GithubApiClient>()
        }

        describe("QueryHarnessRepositoryService 클래스의") {
            describe("execute 메서드는") {
                context("설치된 레포, 설치 전 레포, 지원하지 않는 주소가 섞여 있으면") {
                    it("레포마다 지원·설치·동기화 활성화 여부를 함께 반환해야 한다") {
                        val projects = listOf(HarnessProjectResDto(1L, "DataGSM"))
                        val app = GithubRepositoryRef("acme", "app")
                        every { mockResolver.findMyRepositories() } returns
                            MyHarnessRepositories(
                                github =
                                    listOf(
                                        MyHarnessRepository(api, projects),
                                        MyHarnessRepository(app, projects),
                                        MyHarnessRepository(web, projects),
                                    ),
                                unsupported = listOf(MyUnsupportedRepository("https://gitlab.com/acme/api", projects)),
                            )
                        every { mockAccessor.findInstallationId(api) } returns 42L
                        every { mockAccessor.findInstallationId(app) } returns 43L
                        every { mockAccessor.findInstallationId(web) } returns null
                        every { mockAccessor.findSyncEnabled(api, 42L) } returns true
                        every { mockAccessor.findSyncEnabled(app, 43L) } returns false
                        val service = QueryHarnessRepositoryServiceImpl(mockResolver, mockAccessor)

                        val result = service.execute()

                        result.totalElements shouldBe 4
                        result.repositories.map { it.supported } shouldContainExactly listOf(true, true, true, false)
                        result.repositories.map { it.installed } shouldContainExactly listOf(true, true, false, false)
                        result.repositories.map { it.enabled } shouldContainExactly listOf(true, false, null, null)
                        result.repositories[0].url shouldBe "https://github.com/acme/api"
                        result.repositories[0].projects shouldBe projects
                        result.repositories[3].url shouldBe "https://gitlab.com/acme/api"
                        result.repositories[3].fullName shouldBe null
                        verify(exactly = 0) { mockAccessor.findSyncEnabled(web, any()) }
                    }
                }
            }
        }

        describe("QueryHarnessInstallUrlService 클래스의") {
            describe("execute 메서드는") {
                lateinit var service: QueryHarnessInstallUrlService

                beforeEach {
                    service = QueryHarnessInstallUrlServiceImpl(mockResolver, mockAccessor, mockGithubApiClient)
                    every { mockResolver.requireMyRepository("acme", "web") } returns web
                    every { mockAccessor.findInstallationId(web) } returns null
                    every { mockAccessor.getAppSlug() } returns "ai-harness"
                    every { mockAccessor.sourceInstallationToken() } returns "ghs_source"
                }

                context("소유자 계정을 조회할 수 있으면") {
                    it("소유자 계정이 선택된 설치 주소를 반환해야 한다") {
                        every { mockGithubApiClient.findAccount("ghs_source", "acme") } returns GithubAccountApiResponse(77L, "acme")

                        val result = service.execute("acme", "web")

                        result.installUrl shouldBe "https://github.com/apps/ai-harness/installations/new/permissions?target_id=77"
                        result.installed shouldBe false
                    }
                }

                context("소유자 계정을 조회하지 못하면") {
                    it("계정 선택 화면부터 시작하는 주소를 반환해야 한다") {
                        every { mockAccessor.sourceInstallationToken() } throws
                            ExpectedException("AI 하네스 원본을 읽을 수 없습니다.", HttpStatus.SERVICE_UNAVAILABLE)

                        val result = service.execute("acme", "web")

                        result.installUrl shouldBe "https://github.com/apps/ai-harness/installations/new"
                    }
                }
            }
        }
    })
