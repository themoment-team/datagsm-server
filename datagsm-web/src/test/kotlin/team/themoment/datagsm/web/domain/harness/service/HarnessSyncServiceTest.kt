package team.themoment.datagsm.web.domain.harness.service

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.springframework.http.HttpStatus
import org.springframework.web.client.ResourceAccessException
import team.themoment.datagsm.common.domain.harness.constant.HarnessSyncRunState
import team.themoment.datagsm.web.domain.harness.dto.internal.GithubRepositoryRef
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessManifest
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessManifestItem
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessRepositoryContext
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessSyncConfig
import team.themoment.datagsm.web.domain.harness.service.impl.RequestHarnessSyncServiceImpl
import team.themoment.datagsm.web.domain.harness.support.HarnessGithubAccessor
import team.themoment.datagsm.web.domain.harness.support.HarnessSyncWorkflowAccessor
import team.themoment.datagsm.web.global.data.HarnessEnvironment
import team.themoment.datagsm.web.global.thirdparty.github.GithubApiClient
import team.themoment.datagsm.web.global.thirdparty.github.dto.GithubWorkflowDispatchApiResponse
import team.themoment.datagsm.web.global.thirdparty.github.dto.GithubWorkflowRunApiResponse
import team.themoment.sdk.exception.ExpectedException
import java.io.File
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
                manifest =
                    HarnessManifest(
                        items =
                            listOf(
                                HarnessManifestItem(id = "rules", src = "rules/", dest = "rules/", groups = listOf("core"), domain = null),
                            ),
                        defaults = listOf("core"),
                    ),
                configSource = null,
                config = config,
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

                context("GitHub이 실행 정보를 돌려주지 않으면") {
                    it("이미 요청된 실행이므로 실패하지 않고 진행 중인 이 레포의 실행 주소를 반환해야 한다") {
                        every { mockGithubApiClient.dispatchWorkflow(any(), any(), any(), any(), any(), any()) } returns null
                        every { mockGithubApiClient.listDispatchedWorkflowRuns(any(), any(), any(), any()) } returns
                            listOf(run("Sync AI Harness files · Acme/API", status = "queued", conclusion = null))
                        val accessor = HarnessSyncWorkflowAccessor(syncEnvironment, mockGithubApiClient)

                        accessor.dispatch(repository) shouldBe "https://github.com/run/1"
                    }
                }

                context("GitHub이 실행 정보를 돌려주지 않고 진행 중인 실행도 찾지 못하면") {
                    it("동기화 워크플로 실행 목록 주소를 반환해야 한다") {
                        every { mockGithubApiClient.dispatchWorkflow(any(), any(), any(), any(), any(), any()) } returns null
                        every { mockGithubApiClient.listDispatchedWorkflowRuns(any(), any(), any(), any()) } throws
                            ExpectedException("GitHub 요청을 처리하지 못했습니다.", HttpStatus.BAD_GATEWAY)
                        val accessor = HarnessSyncWorkflowAccessor(syncEnvironment, mockGithubApiClient)

                        accessor.dispatch(repository) shouldBe
                            "https://github.com/themoment-team/datagsm-server/actions/workflows/sync.yaml"
                    }
                }

                context("실행 요청의 응답이 늦어 끊겼지만 진행 중인 이 레포의 실행이 있으면") {
                    it("이미 시작된 실행이므로 그 실행 주소를 반환해야 한다") {
                        every { mockGithubApiClient.dispatchWorkflow(any(), any(), any(), any(), any(), any()) } throws
                            ResourceAccessException("Read timed out")
                        every { mockGithubApiClient.listDispatchedWorkflowRuns(any(), any(), any(), any()) } returns
                            listOf(run("Sync AI Harness files · Acme/API", status = "queued", conclusion = null))
                        val accessor = HarnessSyncWorkflowAccessor(syncEnvironment, mockGithubApiClient)

                        accessor.dispatch(repository) shouldBe "https://github.com/run/1"
                    }
                }

                context("실행 요청의 응답이 늦어 끊겼고 진행 중인 이 레포의 실행도 없으면") {
                    it("GitHub 요청 실패 오류를 던져야 한다") {
                        every { mockGithubApiClient.dispatchWorkflow(any(), any(), any(), any(), any(), any()) } throws
                            ResourceAccessException("Read timed out")
                        every { mockGithubApiClient.listDispatchedWorkflowRuns(any(), any(), any(), any()) } returns
                            listOf(run("Sync AI Harness files · Acme/API"))
                        val accessor = HarnessSyncWorkflowAccessor(syncEnvironment, mockGithubApiClient)

                        val exception = shouldThrow<ExpectedException> { accessor.dispatch(repository) }

                        exception.statusCode shouldBe HttpStatus.BAD_GATEWAY
                    }
                }
            }

            describe("TARGET_SEPARATOR 값은") {
                it("동기화 워크플로의 run-name이 대상 레포 앞에 붙이는 구분자와 같아야 한다") {
                    val workflow = File("../.github/workflows/datagsm-harness-sync.yaml").readText()

                    val runName = workflow.lines().single { it.startsWith("run-name:") }

                    runName shouldContain "Sync AI Harness files"
                    runName shouldContain "format('${HarnessSyncWorkflowAccessor.TARGET_SEPARATOR}{0}', inputs.target_repo)"
                }
            }
        }

        describe("HarnessRepositoryContext 클래스의") {
            describe("syncBranch와 syncBranches 값은") {
                // list-installed-repos.py의 sync_branch_name, apply-deletions.py의 삭제 브랜치와 같은 규칙이어야 한다
                listOf(
                    Triple(HarnessSyncConfig(), "harness-sync/main", "harness-sync/default"),
                    Triple(HarnessSyncConfig(branchPrefix = "update/", baseBranch = "develop"), "update/develop", "update/default"),
                    Triple(HarnessSyncConfig(branchPrefix = "update"), "update/main", "updatedefault"),
                ).forEach { (config, syncBranch, deletionBranch) ->
                    it("branch_prefix ${config.branchPrefix}, base_branch ${config.baseBranch}이면 $syncBranch 브랜치를 써야 한다") {
                        val result = context(config)

                        result.syncBranch shouldBe syncBranch
                        result.syncBranches shouldBe setOf(syncBranch, deletionBranch)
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
                    every { mockGithubApiClient.hasOpenPullRequest("ghs_token", "Acme", "API", "harness-sync/main") } returns false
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

                context("동기화할 항목을 모두 해제했으면") {
                    it("엔진이 건너뛰므로 충돌 오류를 던지고 실행하지 않아야 한다") {
                        every { mockAccessor.loadContext("acme", "api") } returns context(HarnessSyncConfig(groups = emptyList()))

                        val exception = shouldThrow<ExpectedException> { service.execute("acme", "api") }

                        exception.statusCode shouldBe HttpStatus.CONFLICT
                        verify(exactly = 0) { mockGithubApiClient.dispatchWorkflow(any(), any(), any(), any(), any(), any()) }
                    }
                }

                context("엔진이 쓰는 동기화 브랜치의 PR이 열려 있으면") {
                    it("충돌 오류를 던져야 한다") {
                        every { mockAccessor.loadContext("acme", "api") } returns
                            context(HarnessSyncConfig(branchPrefix = "update/", baseBranch = "develop"))
                        every { mockGithubApiClient.hasOpenPullRequest("ghs_token", "Acme", "API", "update/develop") } returns true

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
