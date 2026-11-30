package team.themoment.datagsm.web.domain.harness.support

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.springframework.http.HttpStatus
import team.themoment.datagsm.web.domain.harness.dto.internal.GithubRepositoryRef
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessManifest
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessRepositoryContext
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessSyncConfig
import team.themoment.datagsm.web.global.data.HarnessEnvironment
import team.themoment.datagsm.web.global.thirdparty.github.GithubApiClient
import team.themoment.datagsm.web.global.thirdparty.github.GithubAppTokenProvider
import team.themoment.datagsm.web.global.thirdparty.github.dto.GithubInstallationApiResponse
import team.themoment.sdk.exception.ExpectedException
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
