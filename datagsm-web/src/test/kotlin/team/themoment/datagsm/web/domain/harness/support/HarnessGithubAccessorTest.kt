package team.themoment.datagsm.web.domain.harness.support

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.springframework.http.HttpStatus
import org.springframework.web.client.ResourceAccessException
import team.themoment.datagsm.web.domain.harness.dto.internal.GithubRepositoryRef
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessManifest
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessRepositoryContext
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessSyncConfig
import team.themoment.datagsm.web.global.data.HarnessEnvironment
import team.themoment.datagsm.web.global.thirdparty.github.GithubApiClient
import team.themoment.datagsm.web.global.thirdparty.github.GithubAppTokenProvider
import team.themoment.datagsm.web.global.thirdparty.github.dto.GithubInstallationApiResponse
import team.themoment.sdk.exception.ExpectedException
import java.io.File
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

class HarnessGithubAccessorTest :
    DescribeSpec({

        class MutableClock(
            var now: Instant,
        ) : Clock() {
            override fun getZone(): ZoneId = ZoneOffset.UTC

            override fun withZone(zone: ZoneId?): Clock = this

            override fun instant(): Instant = now
        }

        val api = GithubRepositoryRef("acme", "api")
        val source = GithubRepositoryRef("themoment-team", "datagsm-server")
        val manifestSource = "items:\n  - { id: a, src: a/, dest: a/, groups: [claude] }\ndefaults: [claude]\n"

        lateinit var mockTokenProvider: GithubAppTokenProvider
        lateinit var mockGithubApiClient: GithubApiClient
        lateinit var clock: MutableClock
        lateinit var accessor: HarnessGithubAccessor

        fun context(config: HarnessSyncConfig = HarnessSyncConfig()) =
            HarnessRepositoryContext(
                repository = api,
                installationToken = "ghs_api",
                defaultBranch = "main",
                manifest = HarnessManifest(items = emptyList(), defaults = emptyList()),
                configSource = "enabled: true\n",
                config = config,
            )

        beforeEach {
            mockTokenProvider = mockk<GithubAppTokenProvider>()
            mockGithubApiClient = mockk<GithubApiClient>()
            clock = MutableClock(Instant.parse("2026-11-30T00:00:00Z"))
            accessor = HarnessGithubAccessor(HarnessEnvironment(), mockTokenProvider, mockGithubApiClient, mockk(), clock)
            every { mockTokenProvider.getAppJwt() } returns "app-jwt"
            every { mockTokenProvider.getInstallationToken(1L) } returns "ghs_source"
            every { mockGithubApiClient.findRepositoryInstallation("app-jwt", source.owner, source.repo) } returns
                GithubInstallationApiResponse(1L)
        }

        describe("HarnessGithubAccessor 클래스의") {
            describe("findInstallationId 메서드는") {
                context("설치된 레포를 다시 조회하면") {
                    it("60초 동안은 GitHub에 다시 묻지 않아야 한다") {
                        every { mockGithubApiClient.findRepositoryInstallation("app-jwt", "acme", "api") } returns
                            GithubInstallationApiResponse(42L)

                        accessor.findInstallationId(api) shouldBe 42L
                        clock.now = clock.now.plus(Duration.ofSeconds(59))
                        accessor.findInstallationId(GithubRepositoryRef("ACME", "Api")) shouldBe 42L
                        clock.now = clock.now.plus(Duration.ofSeconds(2))
                        accessor.findInstallationId(api) shouldBe 42L

                        verify(exactly = 2) { mockGithubApiClient.findRepositoryInstallation("app-jwt", "acme", "api") }
                    }
                }

                context("설치되지 않은 레포면") {
                    it("설치 직후 바로 반영되도록 결과를 캐시하지 않아야 한다") {
                        every { mockGithubApiClient.findRepositoryInstallation("app-jwt", "acme", "api") } returnsMany
                            listOf(null, GithubInstallationApiResponse(42L))

                        accessor.findInstallationId(api) shouldBe null
                        accessor.findInstallationId(api) shouldBe 42L
                    }
                }
            }

            describe("findSyncEnabled 메서드는") {
                beforeEach {
                    every { mockTokenProvider.getInstallationToken(42L) } returns "ghs_api"
                }

                context("기본 브랜치 설정에서 동기화를 껐으면") {
                    it("false를 돌려주고 60초 동안은 다시 읽지 않아야 한다") {
                        every { mockGithubApiClient.findFileContent("ghs_api", "acme", "api", ".harness/sync.yml", null) } returns
                            "enabled: false\n"

                        accessor.findSyncEnabled(api, 42L) shouldBe false
                        accessor.findSyncEnabled(api, 42L) shouldBe false
                        clock.now = clock.now.plus(Duration.ofSeconds(61))
                        accessor.findSyncEnabled(api, 42L) shouldBe false

                        verify(exactly = 2) { mockGithubApiClient.findFileContent(any(), any(), any(), any(), any()) }
                    }
                }

                context("설정 파일이 없으면") {
                    it("동기화 엔진처럼 켜진 것으로 봐야 한다") {
                        every { mockGithubApiClient.findFileContent("ghs_api", "acme", "api", ".harness/sync.yml", null) } returns null

                        accessor.findSyncEnabled(api, 42L) shouldBe true
                    }
                }

                context("설정 파일 형식이 올바르지 않으면") {
                    it("목록 전체가 실패하지 않도록 null을 돌려주고 캐시하지 않아야 한다") {
                        every { mockGithubApiClient.findFileContent("ghs_api", "acme", "api", ".harness/sync.yml", null) } returnsMany
                            listOf("enabled: [\n", "enabled: true\n")

                        accessor.findSyncEnabled(api, 42L) shouldBe null
                        accessor.findSyncEnabled(api, 42L) shouldBe true
                    }
                }

                context("GitHub에 닿지 못해 설정 파일을 읽지 못하면") {
                    it("목록 전체가 실패하지 않도록 null을 돌려주고 캐시하지 않아야 한다") {
                        every { mockGithubApiClient.findFileContent("ghs_api", "acme", "api", ".harness/sync.yml", null) } throws
                            ResourceAccessException("Read timed out") andThen "enabled: true\n"

                        accessor.findSyncEnabled(api, 42L) shouldBe null
                        accessor.findSyncEnabled(api, 42L) shouldBe true
                    }
                }

                listOf(
                    "base_branch: release/\n",
                    "branch_prefix: ../x\n",
                ).forEach { source ->
                    context("켜져 있지만 엔진이 건너뛰는 브랜치 설정(${source.trim()})이면") {
                        it("설정을 읽지 못한 것으로 보고 null을 돌려줘야 한다") {
                            every { mockGithubApiClient.findFileContent("ghs_api", "acme", "api", ".harness/sync.yml", null) } returns
                                source

                            accessor.findSyncEnabled(api, 42L) shouldBe null
                        }
                    }
                }

                context("꺼져 있으면 브랜치 설정이 잘못되어도") {
                    it("엔진처럼 브랜치 값을 검사하지 않고 false를 돌려줘야 한다") {
                        every { mockGithubApiClient.findFileContent("ghs_api", "acme", "api", ".harness/sync.yml", null) } returns
                            "enabled: false\nbase_branch: release/\n"

                        accessor.findSyncEnabled(api, 42L) shouldBe false
                    }
                }
            }

            describe("BRANCH_PREFIX_PATTERN 값은") {
                it("동기화 엔진의 SAFE_BRANCH_PREFIX_PATTERN과 같아야 한다") {
                    val engine = File("../harness/scripts/list-installed-repos.py").readText()

                    engine shouldContain "SAFE_BRANCH_PREFIX_PATTERN = re.compile(r\"${HarnessGithubAccessor.BRANCH_PREFIX_PATTERN}\")"
                }
            }

            describe("loadManifest 메서드는") {
                context("60초 안에 다시 읽으면") {
                    it("캐시한 manifest를 돌려주고, 지나면 다시 읽어야 한다") {
                        every {
                            mockGithubApiClient.findFileContent(
                                "ghs_source",
                                source.owner,
                                source.repo,
                                "harness/sync-manifest.yml",
                                "master",
                            )
                        } returns manifestSource

                        accessor.loadManifest().items.size shouldBe 1
                        accessor.loadManifest().items.size shouldBe 1
                        clock.now = clock.now.plus(Duration.ofSeconds(61))
                        accessor.loadManifest().items.size shouldBe 1

                        verify(exactly = 2) {
                            mockGithubApiClient.findFileContent(any(), any(), any(), "harness/sync-manifest.yml", any())
                        }
                    }
                }
            }

            describe("loadTargetConfig 메서드는") {
                context("기본 브랜치가 대상이면") {
                    it("이미 읽은 기본 브랜치 설정을 그대로 써야 한다") {
                        every { mockGithubApiClient.findBranchHeadSha("ghs_api", "acme", "api", "main") } returns "main-sha"

                        val result = accessor.loadTargetConfig(context(), null)

                        result.branch shouldBe "main"
                        result.headSha shouldBe "main-sha"
                        result.configSource shouldBe "enabled: true\n"
                        verify(exactly = 0) { mockGithubApiClient.findFileContent(any(), any(), any(), any(), any()) }
                    }
                }

                context("설정의 base_branch가 기본 브랜치와 다르면") {
                    it("그 브랜치의 설정 파일을 읽어야 한다") {
                        every { mockGithubApiClient.findBranchHeadSha("ghs_api", "acme", "api", "develop") } returns "develop-sha"
                        every { mockGithubApiClient.findFileContent("ghs_api", "acme", "api", ".harness/sync.yml", "develop") } returns
                            "enabled: false\n"

                        val result = accessor.loadTargetConfig(context(HarnessSyncConfig(baseBranch = "develop")), null)

                        result.branch shouldBe "develop"
                        result.config.enabled shouldBe false
                    }
                }

                context("대상 브랜치가 없으면") {
                    it("잘못된 요청 오류를 던져야 한다") {
                        every { mockGithubApiClient.findBranchHeadSha("ghs_api", "acme", "api", "release") } returns null

                        val exception = shouldThrow<ExpectedException> { accessor.loadTargetConfig(context(), "release") }

                        exception.statusCode shouldBe HttpStatus.BAD_REQUEST
                    }
                }

                context("레포 설정의 base_branch가 안전하지 않은 이름이면") {
                    it("GitHub을 호출하지 않고 잘못된 요청 오류를 던져야 한다") {
                        val exception =
                            shouldThrow<ExpectedException> {
                                accessor.loadTargetConfig(context(HarnessSyncConfig(baseBranch = "../../other/git/refs")), null)
                            }

                        exception.statusCode shouldBe HttpStatus.BAD_REQUEST
                        verify(exactly = 0) { mockGithubApiClient.findBranchHeadSha(any(), any(), any(), any()) }
                    }
                }
            }
        }
    })
