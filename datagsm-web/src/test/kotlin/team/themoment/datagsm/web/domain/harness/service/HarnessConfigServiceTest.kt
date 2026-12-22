package team.themoment.datagsm.web.domain.harness.service

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.string.shouldStartWith
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.springframework.http.HttpStatus
import team.themoment.datagsm.common.domain.harness.constant.HarnessPullRequestState
import team.themoment.datagsm.common.domain.harness.constant.HarnessSyncRunState
import team.themoment.datagsm.common.domain.harness.dto.request.CreateHarnessConfigPullRequestReqDto
import team.themoment.datagsm.common.domain.harness.dto.request.PreviewHarnessConfigReqDto
import team.themoment.datagsm.web.domain.harness.dto.internal.GithubRepositoryRef
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessManifest
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessManifestItem
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessRepositoryContext
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessSyncConfig
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessSyncOverride
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessTargetConfig
import team.themoment.datagsm.web.domain.harness.service.impl.CreateHarnessConfigPullRequestServiceImpl
import team.themoment.datagsm.web.domain.harness.service.impl.PreviewHarnessConfigServiceImpl
import team.themoment.datagsm.web.domain.harness.service.impl.QueryHarnessRepositoryDetailServiceImpl
import team.themoment.datagsm.web.domain.harness.support.HarnessGithubAccessor
import team.themoment.datagsm.web.domain.harness.support.HarnessSyncWorkflowAccessor
import team.themoment.datagsm.web.global.data.HarnessEnvironment
import team.themoment.datagsm.web.global.thirdparty.github.GithubApiClient
import team.themoment.datagsm.web.global.thirdparty.github.dto.GithubPullRequestApiResponse
import team.themoment.datagsm.web.global.thirdparty.github.dto.GithubWorkflowRunApiResponse
import team.themoment.sdk.exception.ExpectedException
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class HarnessConfigServiceTest :
    DescribeSpec({

        fun item(
            id: String,
            vararg groups: String,
        ) = HarnessManifestItem(id = id, src = "$id/", dest = "$id/", groups = groups.toList(), domain = null)

        val manifest =
            HarnessManifest(
                items =
                    listOf(
                        item("claude/skills/git-commit", "claude"),
                        item("claude/skills/git-commit@v1"),
                        item("claude/skills/test", "claude"),
                        item("claude/hooks/logging"),
                    ),
                defaults = listOf("claude"),
            )
        val repository = GithubRepositoryRef("acme", "api")
        val now = Instant.parse("2026-11-30T03:04:05Z")

        fun context(
            config: HarnessSyncConfig = HarnessSyncConfig(),
            configSource: String? = null,
        ) = HarnessRepositoryContext(
            repository = repository,
            installationToken = "ghs_token",
            defaultBranch = "main",
            manifest = manifest,
            configSource = configSource,
            config = config,
        )

        fun pullRequest(
            number: Int,
            head: String,
            state: String = "closed",
            mergedAt: Instant? = null,
        ) = GithubPullRequestApiResponse(
            number = number,
            title = "PR $number",
            state = state,
            htmlUrl = "https://github.com/acme/api/pull/$number",
            head = GithubPullRequestApiResponse.Ref(head),
            base = GithubPullRequestApiResponse.Ref("main"),
            createdAt = now,
            updatedAt = now,
            mergedAt = mergedAt,
        )

        fun target(
            branch: String,
            config: HarnessSyncConfig = HarnessSyncConfig(),
            configSource: String? = null,
        ) = HarnessTargetConfig(branch = branch, headSha = "$branch-sha", configSource = configSource, config = config)

        lateinit var mockAccessor: HarnessGithubAccessor
        lateinit var mockGithubApiClient: GithubApiClient

        beforeEach {
            mockAccessor = mockk<HarnessGithubAccessor>()
            mockGithubApiClient = mockk<GithubApiClient>(relaxUnitFun = true)
        }

        describe("QueryHarnessRepositoryDetailService 클래스의") {
            describe("execute 메서드는") {
                context("동기화 PR과 다른 PR이 섞여 있으면") {
                    it("동기화 엔진이 만드는 브랜치의 PR과 열린 설정 PR만 골라야 한다") {
                        val config =
                            HarnessSyncConfig(
                                baseBranch = "develop",
                                branchPrefix = "update/",
                                overrides = mapOf("claude/skills/git-commit" to HarnessSyncOverride.Pin("v1")),
                            )
                        every { mockAccessor.loadContext("acme", "api") } returns context(config)
                        every { mockGithubApiClient.listRecentPullRequests("ghs_token", "acme", "api", "all") } returns
                            listOf(
                                pullRequest(9, "update/develop", state = "open"),
                                pullRequest(8, "update/add-login"),
                                pullRequest(7, "harness-config/20261129000000-abc123", state = "open"),
                                pullRequest(6, "update/default", mergedAt = now),
                                pullRequest(5, "update/develop", mergedAt = now),
                            )
                        val service =
                            QueryHarnessRepositoryDetailServiceImpl(
                                mockAccessor,
                                mockGithubApiClient,
                                HarnessSyncWorkflowAccessor(HarnessEnvironment(), mockGithubApiClient),
                            )

                        val result = service.execute("acme", "api")

                        result.latestSyncRun shouldBe null
                        result.recentSyncPullRequests.map { it.number } shouldContainExactly listOf(9, 6, 5)
                        result.recentSyncPullRequests.map { it.state } shouldContainExactly
                            listOf(HarnessPullRequestState.OPEN, HarnessPullRequestState.MERGED, HarnessPullRequestState.MERGED)
                        result.openConfigPullRequest?.number shouldBe 7
                        result.config.groups shouldContainExactly listOf("claude")
                        result.config.usesDefaultGroups shouldBe true
                        result.items.map { it.id } shouldContainExactly
                            listOf("claude/skills/git-commit", "claude/skills/test", "claude/hooks/logging")
                        result.items[0].pinnedVersion shouldBe "v1"
                        result.items[0].availableVersions shouldContainExactly listOf("v1")
                        result.items.map { it.selected } shouldContainExactly listOf(true, true, false)
                    }
                }

                context("이 레포만 대상으로 한 동기화 실행 기록이 있으면") {
                    it("가장 최근 실행의 요청 시각, 상태, 주소를 함께 반환해야 한다") {
                        every { mockAccessor.loadContext("acme", "api") } returns context()
                        every { mockGithubApiClient.listRecentPullRequests("ghs_token", "acme", "api", "all") } returns emptyList()
                        every { mockGithubApiClient.listDispatchedWorkflowRuns("sync-token", any(), any(), any()) } returns
                            listOf(
                                GithubWorkflowRunApiResponse(
                                    id = 1,
                                    displayTitle = "Sync AI Harness files · acme/api",
                                    status = "in_progress",
                                    conclusion = null,
                                    htmlUrl = "https://github.com/run/1",
                                    createdAt = now,
                                ),
                            )
                        val service =
                            QueryHarnessRepositoryDetailServiceImpl(
                                mockAccessor,
                                mockGithubApiClient,
                                HarnessSyncWorkflowAccessor(
                                    HarnessEnvironment(sync = HarnessEnvironment.Sync(token = "sync-token")),
                                    mockGithubApiClient,
                                ),
                            )

                        val result = service.execute("acme", "api")

                        result.latestSyncRun?.state shouldBe HarnessSyncRunState.IN_PROGRESS
                        result.latestSyncRun?.requestedAt shouldBe now
                        result.latestSyncRun?.url shouldBe "https://github.com/run/1"
                    }
                }

                context("동기화 실행 기록을 읽지 못하면") {
                    it("상세 조회는 실패하지 않고 실행 기록만 비워야 한다") {
                        every { mockAccessor.loadContext("acme", "api") } returns context()
                        every { mockGithubApiClient.listRecentPullRequests("ghs_token", "acme", "api", "all") } returns emptyList()
                        every { mockGithubApiClient.listDispatchedWorkflowRuns(any(), any(), any(), any()) } throws
                            ExpectedException("GitHub 요청을 처리하지 못했습니다.", HttpStatus.BAD_GATEWAY)
                        val service =
                            QueryHarnessRepositoryDetailServiceImpl(
                                mockAccessor,
                                mockGithubApiClient,
                                HarnessSyncWorkflowAccessor(
                                    HarnessEnvironment(sync = HarnessEnvironment.Sync(token = "sync-token")),
                                    mockGithubApiClient,
                                ),
                            )

                        val result = service.execute("acme", "api")

                        result.latestSyncRun shouldBe null
                    }
                }
            }
        }

        describe("PreviewHarnessConfigService 클래스의") {
            describe("execute 메서드는") {
                context("그룹 항목 하나를 해제하고 그룹 밖 항목을 고르면") {
                    it("새 설정 파일과 추가·제거 항목을 반환해야 한다") {
                        every { mockAccessor.loadContext("acme", "api") } returns context()
                        every { mockAccessor.loadTargetConfig(any(), null) } returns target("main")
                        val service = PreviewHarnessConfigServiceImpl(mockAccessor)

                        val result =
                            service.execute(
                                "acme",
                                "api",
                                PreviewHarnessConfigReqDto(
                                    enabled = true,
                                    selectedItemIds = listOf("claude/skills/git-commit", "claude/hooks/logging"),
                                ),
                            )

                        result.changed shouldBe true
                        result.addedItemIds shouldContainExactly listOf("claude/hooks/logging")
                        result.removedItemIds shouldContainExactly listOf("claude/skills/test")
                        result.content shouldBe
                            "enabled: true\noverrides:\n  claude/hooks/logging: true\n  claude/skills/test: false\n"
                        result.currentContent shouldBe null
                    }
                }

                context("현재와 같은 선택이면") {
                    it("바뀌지 않았다고 반환해야 한다") {
                        every { mockAccessor.loadContext("acme", "api") } returns context()
                        every { mockAccessor.loadTargetConfig(any(), null) } returns target("main")
                        val service = PreviewHarnessConfigServiceImpl(mockAccessor)

                        val result =
                            service.execute(
                                "acme",
                                "api",
                                PreviewHarnessConfigReqDto(true, listOf("claude/skills/git-commit", "claude/skills/test")),
                            )

                        result.changed shouldBe false
                    }
                }

                context("같은 항목을 고르고 그룹만 빈 목록으로 바꾸면") {
                    it("받는 항목은 그대로지만 고정 선택으로 바뀌었다고 반환해야 한다") {
                        every { mockAccessor.loadContext("acme", "api") } returns context()
                        every { mockAccessor.loadTargetConfig(any(), null) } returns target("main")
                        val service = PreviewHarnessConfigServiceImpl(mockAccessor)

                        val result =
                            service.execute(
                                "acme",
                                "api",
                                PreviewHarnessConfigReqDto(
                                    enabled = true,
                                    selectedItemIds = listOf("claude/skills/git-commit", "claude/skills/test"),
                                    groups = emptyList(),
                                ),
                            )

                        result.changed shouldBe true
                        result.addedItemIds shouldBe emptyList()
                        result.removedItemIds shouldBe emptyList()
                        result.content shouldContain "claude/skills/git-commit: true"
                    }
                }

                context("기본 브랜치 설정에만 있는 사라진 그룹을 다른 대상 브랜치로 다시 보내면") {
                    it("오류 없이 그 그룹을 받는 설정을 반환해야 한다") {
                        every { mockAccessor.loadContext("acme", "api") } returns
                            context(config = HarnessSyncConfig(baseBranch = "develop", groups = listOf("claude", "legacy")))
                        every { mockAccessor.loadTargetConfig(any(), null) } returns target("develop")
                        val service = PreviewHarnessConfigServiceImpl(mockAccessor)

                        val result =
                            service.execute(
                                "acme",
                                "api",
                                PreviewHarnessConfigReqDto(
                                    enabled = true,
                                    selectedItemIds = listOf("claude/skills/git-commit", "claude/skills/test"),
                                    groups = listOf("claude", "legacy"),
                                ),
                            )

                        result.changed shouldBe true
                        result.content shouldContain "- legacy"
                    }
                }
            }
        }

        describe("CreateHarnessConfigPullRequestService 클래스의") {
            describe("execute 메서드는") {
                lateinit var service: CreateHarnessConfigPullRequestService
                val disableRequest =
                    CreateHarnessConfigPullRequestReqDto(
                        enabled = false,
                        selectedItemIds = listOf("claude/skills/git-commit", "claude/skills/test"),
                        baseBranch = "develop",
                    )

                beforeEach {
                    service =
                        CreateHarnessConfigPullRequestServiceImpl(mockAccessor, mockGithubApiClient, Clock.fixed(now, ZoneOffset.UTC))
                    every { mockAccessor.loadContext("acme", "api") } returns context(configSource = "groups: [claude]\n")
                    every { mockGithubApiClient.listRecentPullRequests("ghs_token", "acme", "api", "open") } returns emptyList()
                    every { mockAccessor.loadTargetConfig(any(), "develop") } returns target("develop")
                    every { mockGithubApiClient.findFileSha("ghs_token", "acme", "api", ".harness/sync.yml", any()) } returns "file-sha"
                    every { mockGithubApiClient.createPullRequest(any(), any(), any(), any(), any(), any(), any()) } answers {
                        pullRequest(11, arg(3), state = "open")
                    }
                }

                context("동기화를 끄는 요청이면") {
                    it("대상 브랜치에서 새 브랜치를 만들고 설정 파일을 덮어쓴 PR을 만들어야 한다") {
                        val branch = slot<String>()
                        val content = slot<String>()
                        val body = slot<String>()
                        every {
                            mockGithubApiClient.createPullRequest(any(), any(), any(), capture(branch), "develop", any(), capture(body))
                        } answers { pullRequest(11, arg(3), state = "open") }
                        every {
                            mockGithubApiClient.putFileContent(any(), any(), any(), any(), any(), any(), capture(content), "file-sha")
                        } returns Unit

                        val result = service.execute("acme", "api", disableRequest)

                        result.number shouldBe 11
                        result.state shouldBe HarnessPullRequestState.OPEN
                        branch.captured shouldStartWith "harness-config/20261130030405-"
                        verify { mockGithubApiClient.createBranch("ghs_token", "acme", "api", branch.captured, "develop-sha") }
                        content.captured shouldBe "enabled: false\n"
                        body.captured shouldContain "- 동기화 끄기"
                        body.captured shouldContain "기본 브랜치(`main`)"
                    }
                }

                context("기본 브랜치로 보내는 요청이면") {
                    it("기본 브랜치 반영 안내를 넣지 않아야 한다") {
                        val body = slot<String>()
                        every { mockAccessor.loadTargetConfig(any(), null) } returns target("main")
                        every {
                            mockGithubApiClient.createPullRequest(any(), any(), any(), any(), "main", any(), capture(body))
                        } answers { pullRequest(12, arg(3), state = "open") }

                        service.execute("acme", "api", disableRequest.copy(baseBranch = null))

                        body.captured shouldNotContain "기본 브랜치에 반영된 뒤"
                        body.captured shouldNotContain "주석과 키 순서"
                    }
                }

                context("레포 설정의 language가 ko이면") {
                    it("PR 제목은 [scope] 형식으로, 커밋 메시지는 그대로 써야 한다") {
                        val title = slot<String>()
                        val message = slot<String>()
                        every { mockAccessor.loadContext("acme", "api") } returns
                            context(config = HarnessSyncConfig(language = "ko"), configSource = "language: ko\n")
                        every {
                            mockGithubApiClient.createPullRequest(any(), any(), any(), any(), "develop", capture(title), any())
                        } answers { pullRequest(14, arg(3), state = "open") }
                        every {
                            mockGithubApiClient.putFileContent(any(), any(), any(), any(), any(), capture(message), any(), any())
                        } returns Unit

                        service.execute("acme", "api", disableRequest)

                        title.captured shouldBe "[global] AI 하네스 동기화 설정 변경"
                        message.captured shouldBe "chore: AI 하네스 동기화 설정 변경"
                    }
                }

                context("레포 설정에 language가 없으면") {
                    it("기존 PR 제목을 써야 한다") {
                        val title = slot<String>()
                        every {
                            mockGithubApiClient.createPullRequest(any(), any(), any(), any(), "develop", capture(title), any())
                        } answers { pullRequest(15, arg(3), state = "open") }

                        service.execute("acme", "api", disableRequest)

                        title.captured shouldBe "chore: AI 하네스 동기화 설정 변경"
                    }
                }

                context("자동으로 받는 그룹을 바꾸면") {
                    it("PR 본문에 바뀐 그룹을 적어야 한다") {
                        val body = slot<String>()
                        every {
                            mockGithubApiClient.createPullRequest(any(), any(), any(), any(), "develop", any(), capture(body))
                        } answers { pullRequest(16, arg(3), state = "open") }

                        service.execute("acme", "api", disableRequest.copy(groups = emptyList()))

                        body.captured shouldContain "- 자동으로 받는 그룹: 없음 (고른 항목만 받음)"
                    }
                }

                context("대상 브랜치에 기존 설정 파일이 있으면") {
                    it("주석과 키 순서가 유지되지 않는다는 안내를 넣어야 한다") {
                        val body = slot<String>()
                        every { mockAccessor.loadTargetConfig(any(), "develop") } returns
                            target("develop", configSource = "# 설명\nenabled: true\n")
                        every {
                            mockGithubApiClient.createPullRequest(any(), any(), any(), any(), "develop", any(), capture(body))
                        } answers { pullRequest(13, arg(3), state = "open") }

                        service.execute("acme", "api", disableRequest)

                        body.captured shouldContain "기존 파일의 주석과 키 순서는 유지되지 않습니다."
                    }
                }

                context("바뀌는 설정이 없으면") {
                    it("잘못된 요청 오류를 던지고 레포에 아무것도 쓰지 않아야 한다") {
                        val exception =
                            shouldThrow<ExpectedException> { service.execute("acme", "api", disableRequest.copy(enabled = true)) }

                        exception.statusCode shouldBe HttpStatus.BAD_REQUEST
                        verify(exactly = 0) { mockGithubApiClient.createBranch(any(), any(), any(), any(), any()) }
                    }
                }

                context("이미 열린 설정 PR이 있으면") {
                    it("충돌 오류를 던져야 한다") {
                        every { mockGithubApiClient.listRecentPullRequests("ghs_token", "acme", "api", "open") } returns
                            listOf(pullRequest(3, "harness-config/20261101000000-aaaaaa", state = "open"))

                        val exception = shouldThrow<ExpectedException> { service.execute("acme", "api", disableRequest) }

                        exception.statusCode shouldBe HttpStatus.CONFLICT
                        verify(exactly = 0) { mockGithubApiClient.createBranch(any(), any(), any(), any(), any()) }
                    }
                }

                context("대상 브랜치의 설정이 이미 요청과 같으면") {
                    it("기본 브랜치가 아니라 대상 브랜치를 기준으로 변경 없음을 판정해야 한다") {
                        every { mockAccessor.loadTargetConfig(any(), "develop") } returns
                            target("develop", HarnessSyncConfig(enabled = false))

                        val exception = shouldThrow<ExpectedException> { service.execute("acme", "api", disableRequest) }

                        exception.statusCode shouldBe HttpStatus.BAD_REQUEST
                        verify(exactly = 0) { mockGithubApiClient.createBranch(any(), any(), any(), any(), any()) }
                    }
                }

                context("브랜치를 만든 뒤 파일 커밋이 실패하면") {
                    it("만든 브랜치를 지우고 오류를 그대로 던져야 한다") {
                        val branch = slot<String>()
                        every { mockGithubApiClient.createBranch(any(), any(), any(), capture(branch), any()) } returns Unit
                        every { mockGithubApiClient.putFileContent(any(), any(), any(), any(), any(), any(), any(), any()) } throws
                            ExpectedException("GitHub 요청을 처리하지 못했습니다.", HttpStatus.BAD_GATEWAY)

                        val exception = shouldThrow<ExpectedException> { service.execute("acme", "api", disableRequest) }

                        exception.statusCode shouldBe HttpStatus.BAD_GATEWAY
                        verify { mockGithubApiClient.deleteBranch("ghs_token", "acme", "api", branch.captured) }
                        verify(exactly = 0) { mockGithubApiClient.createPullRequest(any(), any(), any(), any(), any(), any(), any()) }
                    }
                }
            }
        }
    })
