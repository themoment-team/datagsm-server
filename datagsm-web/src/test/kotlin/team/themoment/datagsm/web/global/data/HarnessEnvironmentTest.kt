package team.themoment.datagsm.web.global.data

import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

class HarnessEnvironmentTest :
    DescribeSpec({

        describe("HarnessEnvironment 클래스의") {
            describe("toString 메서드는") {
                context("private key가 설정되어 있으면") {
                    it("키 내용을 가리고 App ID만 보여야 한다") {
                        val environment =
                            HarnessEnvironment(
                                githubApp =
                                    HarnessEnvironment.GithubApp(
                                        id = "12345",
                                        privateKey = "-----BEGIN RSA PRIVATE KEY-----\nsecret\n-----END RSA PRIVATE KEY-----",
                                    ),
                            )

                        val result = environment.toString()

                        result shouldContain "id=12345"
                        result shouldContain "[MASKED]"
                        result shouldNotContain "secret"
                        result shouldNotContain "BEGIN RSA"
                    }
                }

                context("동기화 대상 목록 토큰이 설정되어 있으면") {
                    it("토큰 값을 가려야 한다") {
                        val environment = HarnessEnvironment(syncTargets = HarnessEnvironment.SyncTargets(token = "sync-secret"))

                        val result = environment.toString()

                        result shouldContain "SyncTargets(token=[MASKED])"
                        result shouldNotContain "sync-secret"
                    }
                }

                context("지금 동기화 토큰이 설정되어 있으면") {
                    it("토큰을 가리고 워크플로 이름만 보여야 한다") {
                        val environment = HarnessEnvironment(sync = HarnessEnvironment.Sync(token = "github_pat_secret"))

                        val result = environment.toString()

                        result shouldContain "workflow=datagsm-harness-sync.yaml"
                        result shouldNotContain "github_pat_secret"
                    }
                }
            }
        }
    })
