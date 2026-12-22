package team.themoment.datagsm.web.global.thirdparty.github

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.header
import org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath
import org.springframework.test.web.client.match.MockRestRequestMatchers.method
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withStatus
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import org.springframework.web.client.RestClient
import team.themoment.sdk.exception.ExpectedException
import java.time.Instant

class GithubApiClientTest :
    DescribeSpec({

        lateinit var server: MockRestServiceServer
        lateinit var githubApiClient: GithubApiClient

        beforeEach {
            val builder = RestClient.builder()
            server = MockRestServiceServer.bindTo(builder).build()
            githubApiClient = GithubApiClient(builder)
        }

        afterEach { server.verify() }

        describe("GithubApiClient 클래스의") {
            describe("findRepositoryInstallation 메서드는") {

                context("App이 설치된 레포면") {
                    it("App JWT로 요청하고 설치 정보를 반환해야 한다") {
                        server
                            .expect(requestTo("https://api.github.com/repos/acme/api/installation"))
                            .andExpect(method(HttpMethod.GET))
                            .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer app-jwt"))
                            .andExpect(header("X-GitHub-Api-Version", "2022-11-28"))
                            .andRespond(withSuccess("""{"id": 42, "app_id": 1}""", MediaType.APPLICATION_JSON))

                        val result = githubApiClient.findRepositoryInstallation("app-jwt", "acme", "api")

                        result?.id shouldBe 42L
                    }
                }

                context("App이 설치되지 않은 레포면") {
                    it("null을 반환해야 한다") {
                        server
                            .expect(requestTo("https://api.github.com/repos/acme/api/installation"))
                            .andRespond(withStatus(HttpStatus.NOT_FOUND))

                        githubApiClient.findRepositoryInstallation("app-jwt", "acme", "api") shouldBe null
                    }
                }

                context("GitHub이 오류를 돌려주면") {
                    it("외부 연동 오류를 던져야 한다") {
                        server
                            .expect(requestTo("https://api.github.com/repos/acme/api/installation"))
                            .andRespond(withStatus(HttpStatus.UNAUTHORIZED))

                        val exception =
                            shouldThrow<ExpectedException> { githubApiClient.findRepositoryInstallation("bad", "acme", "api") }

                        exception.statusCode shouldBe HttpStatus.BAD_GATEWAY
                    }
                }
            }

            describe("createInstallationToken 메서드는") {
                context("토큰 발급에 성공하면") {
                    it("토큰과 만료 시각을 반환해야 한다") {
                        server
                            .expect(requestTo("https://api.github.com/app/installations/42/access_tokens"))
                            .andExpect(method(HttpMethod.POST))
                            .andRespond(
                                withSuccess(
                                    """{"token": "ghs_abc", "expires_at": "2026-11-30T01:00:00Z", "permissions": {}}""",
                                    MediaType.APPLICATION_JSON,
                                ),
                            )

                        val result = githubApiClient.createInstallationToken("app-jwt", 42L)

                        result.token shouldBe "ghs_abc"
                        result.expiresAt shouldBe Instant.parse("2026-11-30T01:00:00Z")
                    }
                }
            }

            describe("getRepository 메서드는") {

                context("레포에 접근할 수 있으면") {
                    it("기본 브랜치와 owner 정보를 반환해야 한다") {
                        server
                            .expect(requestTo("https://api.github.com/repos/acme/api"))
                            .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer ghs_abc"))
                            .andRespond(
                                withSuccess(
                                    """
                                    {"id": 7, "full_name": "acme/api", "default_branch": "main",
                                     "owner": {"id": 3, "login": "acme", "type": "Organization"}, "private": true}
                                    """.trimIndent(),
                                    MediaType.APPLICATION_JSON,
                                ),
                            )

                        val result = githubApiClient.getRepository("ghs_abc", "acme", "api")

                        result.id shouldBe 7L
                        result.defaultBranch shouldBe "main"
                        result.owner.id shouldBe 3L
                        result.owner.login shouldBe "acme"
                    }
                }

                context("레포가 없으면") {
                    it("레포를 찾을 수 없다는 오류를 던져야 한다") {
                        server
                            .expect(requestTo("https://api.github.com/repos/acme/api"))
                            .andRespond(withStatus(HttpStatus.NOT_FOUND))

                        val exception = shouldThrow<ExpectedException> { githubApiClient.getRepository("ghs_abc", "acme", "api") }

                        exception.statusCode shouldBe HttpStatus.NOT_FOUND
                    }
                }
            }

            describe("findFileContent 메서드는") {

                context("파일이 있으면") {
                    it("경로의 슬래시를 유지하고 raw 형식으로 받은 내용을 반환해야 한다") {
                        server
                            .expect(
                                requestTo("https://api.github.com/repos/acme/api/contents/harness/sync-manifest.yml?ref=master"),
                            ).andExpect(header(HttpHeaders.ACCEPT, "application/vnd.github.raw+json"))
                            .andRespond(withSuccess("items: []\n", MediaType.TEXT_PLAIN))

                        val result = githubApiClient.findFileContent("ghs_abc", "acme", "api", "harness/sync-manifest.yml", "master")

                        result shouldBe "items: []\n"
                    }
                }

                context("ref가 null이면") {
                    it("ref 없이 요청해 기본 브랜치에서 읽어야 한다") {
                        server
                            .expect(requestTo("https://api.github.com/repos/acme/api/contents/.harness/sync.yml"))
                            .andRespond(withSuccess("enabled: false\n", MediaType.TEXT_PLAIN))

                        val result = githubApiClient.findFileContent("ghs_abc", "acme", "api", ".harness/sync.yml", ref = null)

                        result shouldBe "enabled: false\n"
                    }
                }

                context("파일이 없으면") {
                    it("null을 반환해야 한다") {
                        server
                            .expect(requestTo("https://api.github.com/repos/acme/api/contents/.harness/sync.yml?ref=feature%2Fx"))
                            .andRespond(withStatus(HttpStatus.NOT_FOUND))

                        githubApiClient.findFileContent("ghs_abc", "acme", "api", ".harness/sync.yml", "feature/x") shouldBe null
                    }
                }
            }

            describe("putFileContent 메서드는") {
                context("기존 파일을 덮어쓰면") {
                    it("내용을 Base64로 인코딩하고 기존 sha와 브랜치를 함께 보내야 한다") {
                        server
                            .expect(requestTo("https://api.github.com/repos/acme/api/contents/.harness/sync.yml"))
                            .andExpect(method(HttpMethod.PUT))
                            .andExpect(jsonPath("$.content").value("ZW5hYmxlZDogZmFsc2UK"))
                            .andExpect(jsonPath("$.branch").value("harness-config/1"))
                            .andExpect(jsonPath("$.sha").value("file-sha"))
                            .andExpect(jsonPath("$.message").value("chore"))
                            .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON))

                        githubApiClient.putFileContent(
                            "ghs_abc",
                            "acme",
                            "api",
                            ".harness/sync.yml",
                            "harness-config/1",
                            "chore",
                            "enabled: false\n",
                            "file-sha",
                        )
                    }
                }

                context("새 파일을 만들면") {
                    it("sha를 보내지 않아야 한다") {
                        server
                            .expect(requestTo("https://api.github.com/repos/acme/api/contents/.harness/sync.yml"))
                            .andExpect(jsonPath("$.sha").doesNotExist())
                            .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON))

                        githubApiClient.putFileContent("ghs_abc", "acme", "api", ".harness/sync.yml", "b", "m", "x", null)
                    }
                }
            }

            describe("findBranchHeadSha 메서드는") {
                context("슬래시가 들어간 브랜치면") {
                    it("경로를 유지해 조회하고 커밋 sha를 반환해야 한다") {
                        server
                            .expect(requestTo("https://api.github.com/repos/acme/api/git/ref/heads/release/v1"))
                            .andRespond(
                                withSuccess("""{"ref": "refs/heads/release/v1", "object": {"sha": "abc"}}""", MediaType.APPLICATION_JSON),
                            )

                        githubApiClient.findBranchHeadSha("ghs_abc", "acme", "api", "release/v1") shouldBe "abc"
                    }
                }

                context("커밋이 없는 빈 레포면") {
                    it("충돌 오류를 던져야 한다") {
                        server
                            .expect(requestTo("https://api.github.com/repos/acme/api/git/ref/heads/main"))
                            .andRespond(withStatus(HttpStatus.CONFLICT))

                        val exception =
                            shouldThrow<ExpectedException> { githubApiClient.findBranchHeadSha("ghs_abc", "acme", "api", "main") }

                        exception.statusCode shouldBe HttpStatus.CONFLICT
                    }
                }
            }

            describe("listBranchNames 메서드는") {
                context("브랜치가 한 페이지를 넘으면") {
                    it("마지막 페이지까지 이어서 읽어야 한다") {
                        val firstPage = (1..100).joinToString(",", "[", "]") { """{"name": "b$it"}""" }
                        server
                            .expect(requestTo("https://api.github.com/repos/acme/api/branches?per_page=100&page=1"))
                            .andRespond(withSuccess(firstPage, MediaType.APPLICATION_JSON))
                        server
                            .expect(requestTo("https://api.github.com/repos/acme/api/branches?per_page=100&page=2"))
                            .andRespond(withSuccess("""[{"name": "main"}]""", MediaType.APPLICATION_JSON))

                        val result = githubApiClient.listBranchNames("ghs_abc", "acme", "api")

                        result.size shouldBe 101
                        result.last() shouldBe "main"
                    }
                }
            }

            describe("dispatchWorkflow 메서드는") {
                context("워크플로를 실행하면") {
                    it("실행 정보를 돌려받도록 요청하고 만들어진 실행의 ID와 주소를 반환해야 한다") {
                        server
                            .expect(
                                requestTo(
                                    "https://api.github.com/repos/themoment-team/datagsm-server/actions/workflows/sync.yaml/dispatches",
                                ),
                            ).andExpect(method(HttpMethod.POST))
                            .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer sync-token"))
                            .andExpect(jsonPath("$.ref").value("master"))
                            .andExpect(jsonPath("$.inputs.target_repo").value("acme/api"))
                            .andExpect(jsonPath("$.return_run_details").value(true))
                            .andRespond(
                                withSuccess(
                                    """{"workflow_run_id": 77, "run_url": "https://api.github.com/x", "html_url": "https://github.com/run/77"}""",
                                    MediaType.APPLICATION_JSON,
                                ),
                            )

                        val result =
                            githubApiClient.dispatchWorkflow(
                                "sync-token",
                                "themoment-team",
                                "datagsm-server",
                                "sync.yaml",
                                "master",
                                mapOf("target_repo" to "acme/api"),
                            )

                        result?.workflowRunId shouldBe 77L
                        result?.htmlUrl shouldBe "https://github.com/run/77"
                    }
                }
                context("GitHub이 실행 정보 없이 응답하면") {
                    it("실패로 보지 않고 null을 반환해야 한다") {
                        server
                            .expect(
                                requestTo(
                                    "https://api.github.com/repos/themoment-team/datagsm-server/actions/workflows/sync.yaml/dispatches",
                                ),
                            ).andRespond(withStatus(HttpStatus.NO_CONTENT))

                        val result =
                            githubApiClient.dispatchWorkflow(
                                "sync-token",
                                "themoment-team",
                                "datagsm-server",
                                "sync.yaml",
                                "master",
                                emptyMap(),
                            )

                        result shouldBe null
                    }
                }

                context("지금 동기화 토큰이 거부되면") {
                    it("다른 GitHub 장애와 구분되도록 서비스를 사용할 수 없다는 오류를 던져야 한다") {
                        server
                            .expect(
                                requestTo(
                                    "https://api.github.com/repos/themoment-team/datagsm-server/actions/workflows/sync.yaml/dispatches",
                                ),
                            ).andRespond(withStatus(HttpStatus.UNAUTHORIZED))

                        val exception =
                            shouldThrow<ExpectedException> {
                                githubApiClient.dispatchWorkflow(
                                    "sync-token",
                                    "themoment-team",
                                    "datagsm-server",
                                    "sync.yaml",
                                    "master",
                                    emptyMap(),
                                )
                            }

                        exception.statusCode shouldBe HttpStatus.SERVICE_UNAVAILABLE
                    }
                }

                context("GitHub에 장애가 있으면") {
                    it("GitHub 요청 실패 오류를 던져야 한다") {
                        server
                            .expect(
                                requestTo(
                                    "https://api.github.com/repos/themoment-team/datagsm-server/actions/workflows/sync.yaml/dispatches",
                                ),
                            ).andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR))

                        val exception =
                            shouldThrow<ExpectedException> {
                                githubApiClient.dispatchWorkflow(
                                    "sync-token",
                                    "themoment-team",
                                    "datagsm-server",
                                    "sync.yaml",
                                    "master",
                                    emptyMap(),
                                )
                            }

                        exception.statusCode shouldBe HttpStatus.BAD_GATEWAY
                    }
                }
            }

            describe("hasOpenPullRequest 메서드는") {
                context("브랜치에서 보낸 열린 PR이 있으면") {
                    it("레포 소유자와 브랜치 이름으로 찾아 true를 반환해야 한다") {
                        server
                            .expect(
                                requestTo(
                                    "https://api.github.com/repos/acme/api/pulls?state=open&head=acme%3Aharness-sync%2Fmain&per_page=1",
                                ),
                            ).andRespond(
                                withSuccess(
                                    """
                                    [{"number": 3, "title": "sync", "state": "open", "html_url": "https://github.com/acme/api/pull/3",
                                      "head": {"ref": "harness-sync/main"}, "base": {"ref": "main"},
                                      "created_at": "2026-12-08T01:02:03Z", "updated_at": "2026-12-08T01:02:03Z", "merged_at": null}]
                                    """.trimIndent(),
                                    MediaType.APPLICATION_JSON,
                                ),
                            )

                        githubApiClient.hasOpenPullRequest("ghs_abc", "acme", "api", "harness-sync/main") shouldBe true
                    }
                }
            }

            describe("listDispatchedWorkflowRuns 메서드는") {
                context("실행 기록이 있으면") {
                    it("workflow_dispatch 실행만 요청하고 실행 목록을 반환해야 한다") {
                        server
                            .expect(
                                requestTo(
                                    "https://api.github.com/repos/themoment-team/datagsm-server/actions/workflows/sync.yaml/runs" +
                                        "?event=workflow_dispatch&per_page=100",
                                ),
                            ).andRespond(
                                withSuccess(
                                    """
                                    {"total_count": 1, "workflow_runs": [{
                                      "id": 77, "display_title": "Sync AI Harness files · acme/api", "status": "completed",
                                      "conclusion": "success", "html_url": "https://github.com/run/77", "created_at": "2026-12-08T01:02:03Z"
                                    }]}
                                    """.trimIndent(),
                                    MediaType.APPLICATION_JSON,
                                ),
                            )

                        val result =
                            githubApiClient.listDispatchedWorkflowRuns(
                                "sync-token",
                                "themoment-team",
                                "datagsm-server",
                                "sync.yaml",
                            )

                        result.single().displayTitle shouldBe "Sync AI Harness files · acme/api"
                        result.single().conclusion shouldBe "success"
                        result.single().createdAt shouldBe Instant.parse("2026-12-08T01:02:03Z")
                    }
                }
            }
        }
    })
