package team.themoment.datagsm.web.domain.harness.service

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.springframework.http.HttpStatus
import team.themoment.datagsm.common.domain.harness.constant.HarnessSyncRunState
import team.themoment.datagsm.web.domain.harness.dto.internal.GithubRepositoryRef
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessManifest
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessRepositoryContext
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessSyncConfig
import team.themoment.datagsm.web.domain.harness.service.impl.RequestHarnessSyncServiceImpl
import team.themoment.datagsm.web.domain.harness.support.HarnessGithubAccessor
import team.themoment.datagsm.web.domain.harness.support.HarnessSyncWorkflowAccessor
import team.themoment.datagsm.web.global.data.HarnessEnvironment
import team.themoment.datagsm.web.global.thirdparty.github.GithubApiClient
import team.themoment.datagsm.web.global.thirdparty.github.dto.GithubPullRequestApiResponse
import team.themoment.datagsm.web.global.thirdparty.github.dto.GithubWorkflowDispatchApiResponse
import team.themoment.datagsm.web.global.thirdparty.github.dto.GithubWorkflowRunApiResponse
import team.themoment.sdk.exception.ExpectedException
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class HarnessSyncServiceTest :
    DescribeSpec({

        // 사용자가 소문자로 요청해도 GitHub이 돌려준 이름으로 실행해야 엔진이 대상 레포를 찾는다
        val repository = GithubRepositoryRef("Acme", "API")
        val now = Instant.parse("2026-12-08T01:02:03Z")

        fun context(config: HarnessSyncConfig = HarnessSyncConfig()) =
            HarnessRepositoryContext(
                repository = repository,
                installationToken = "ghs_token",
                defaultBranch = "main",
                manifest = HarnessManifest(items = emptyList(), defaults = emptyList()),
                configSource = null,
                config = config,
            )

        fun pullRequest(head: String) =
            GithubPullRequestApiResponse(
                number = 3,
                title = "sync",
                state = "open",
                htmlUrl = "https://github.com/Acme/API/pull/3",
                head = GithubPullRequestApiResponse.Ref(head),
                base = GithubPullRequestApiResponse.Ref("main"),
                createdAt = now,
                updatedAt = now,
                mergedAt = null,
            )

        fun run(
            title: String,
            status: String = "completed",
            conclusion: String? = "success",
        ) = GithubWorkflowRunApiResponse(
            id = 1,
            displayTitle = title,
            status = status,
            conclusion = conclusion,
            htmlUrl = "https://github.com/run/1",
            createdAt = now,
        )

        val syncEnvironment = HarnessEnvironment(sync = HarnessEnvironment.Sync(token = "sync-token", workflow = "sync.yaml"))

        lateinit var mockGithubApiClient: GithubApiClient

        beforeEach {
            mockGithubApiClient = mockk<GithubApiClient>()
        }

        describe("HarnessSyncWorkflowAccessor 클래스의") {
            describe("findLatestRun 메서드는") {
                context("여러 레포의 실행 기록이 섞여 있으면") {
                    it("이 레포만 대상으로 한 가장 최근 실행을 이름 전체로 골라야 한다") {
                        every {
                            mockGithubApiClient.listDispatchedWorkflowRuns("sync-token", "themoment-team", "datagsm-server", "sync.yaml")
                        } returns
                            listOf(
                                run("Sync AI Harness files · Acme/API-docs", status = "in_progress"),
                                run("Sync AI Harness files"),
                                run("Sync AI Harness files · Acme/API", conclusion = "failure"),
                                run("Sync AI Harness files · Acme/API"),
                            )
                        val accessor = HarnessSyncWorkflowAccessor(syncEnvironment, mockGithubApiClient)

                        val result = accessor.findLatestRun(repository)

                        result?.conclusion shouldBe "failure"
                    }
                }

                context("토큰이 설정되지 않았으면") {
                    it("GitHub을 호출하지 않고 null을 반환해야 한다") {
                        val accessor = HarnessSyncWorkflowAccessor(HarnessEnvironment(), mockGithubApiClient)

                        accessor.findLatestRun(repository) shouldBe null
                        verify(exactly = 0) { mockGithubApiClient.listDispatchedWorkflowRuns(any(), any(), any(), any()) }
                    }
                }
            }

            describe("dispatch 메서드는") {
                context("토큰이 설정되지 않았으면") {
                    it("서비스를 사용할 수 없다는 오류를 던져야 한다") {
                        val accessor = HarnessSyncWorkflowAccessor(HarnessEnvironment(), mockGithubApiClient)

                        val exception = shouldThrow<ExpectedException> { accessor.dispatch(repository) }

                        exception.statusCode shouldBe HttpStatus.SERVICE_UNAVAILABLE
                    }
                }
            }
        }

        describe("RequestHarnessSyncService 클래스의") {
            describe("execute 메서드는") {
                lateinit var mockAccessor: HarnessGithubAccessor
                lateinit var service: RequestHarnessSyncService

                beforeEach {
                    mockAccessor = mockk<HarnessGithubAccessor>()
                    service =
                        RequestHarnessSyncServiceImpl(
                            mockAccessor,
                            HarnessSyncWorkflowAccessor(syncEnvironment, mockGithubApiClient),
                            mockGithubApiClient,
                            Clock.fixed(now, ZoneOffset.UTC),
                        )
                    every { mockAccessor.loadContext("acme", "api") } returns context()
                    every { mockGithubApiClient.listRecentPullRequests("ghs_token", "Acme", "API", "open") } returns
                        listOf(pullRequest("harness-sync/feature"), pullRequest("harness-config/20261208000000-abc123"))
                    every { mockGithubApiClient.listDispatchedWorkflowRuns(any(), any(), any(), any()) } returns
                        listOf(run("Sync AI Harness files · Acme/API"))
                    every { mockGithubApiClient.dispatchWorkflow(any(), any(), any(), any(), any(), any()) } returns
                        GithubWorkflowDispatchApiResponse(workflowRunId = 77, htmlUrl = "https://github.com/run/77")
                }

                context("동기화할 수 있는 레포면") {
                    it("GitHub이 돌려준 레포 이름으로 원본 레포의 워크플로를 실행하고 실행 주소를 반환해야 한다") {
                        val result = service.execute("acme", "api")

                        result.url shouldBe "https://github.com/run/77"
                        result.state shouldBe HarnessSyncRunState.IN_PROGRESS
                        result.requestedAt shouldBe now
                        verify {
                            mockGithubApiClient.dispatchWorkflow(
                                "sync-token",
                                "themoment-team",
                                "datagsm-server",
                                "sync.yaml",
                                "master",
                                mapOf("target_repo" to "Acme/API"),
                            )
                        }
                    }
                }

                context("동기화가 꺼져 있으면") {
                    it("충돌 오류를 던지고 실행하지 않아야 한다") {
                        every { mockAccessor.loadContext("acme", "api") } returns context(HarnessSyncConfig(enabled = false))

                        val exception = shouldThrow<ExpectedException> { service.execute("acme", "api") }

                        exception.statusCode shouldBe HttpStatus.CONFLICT
                        verify(exactly = 0) { mockGithubApiClient.dispatchWorkflow(any(), any(), any(), any(), any(), any()) }
                    }
                }

                context("엔진이 쓰는 동기화 브랜치의 PR이 열려 있으면") {
                    it("충돌 오류를 던져야 한다") {
                        every { mockAccessor.loadContext("acme", "api") } returns
                            context(HarnessSyncConfig(branchPrefix = "update/", baseBranch = "develop"))
                        every { mockGithubApiClient.listRecentPullRequests("ghs_token", "Acme", "API", "open") } returns
                            listOf(pullRequest("update/develop"))

                        val exception = shouldThrow<ExpectedException> { service.execute("acme", "api") }

                        exception.statusCode shouldBe HttpStatus.CONFLICT
                    }
                }

                context("이 레포의 동기화가 아직 진행 중이면") {
                    it("충돌 오류를 던져야 한다") {
                        every { mockGithubApiClient.listDispatchedWorkflowRuns(any(), any(), any(), any()) } returns
                            listOf(run("Sync AI Harness files · Acme/API", status = "queued", conclusion = null))

                        val exception = shouldThrow<ExpectedException> { service.execute("acme", "api") }

                        exception.statusCode shouldBe HttpStatus.CONFLICT
                        verify(exactly = 0) { mockGithubApiClient.dispatchWorkflow(any(), any(), any(), any(), any(), any()) }
                    }
                }
            }
        }
    })
