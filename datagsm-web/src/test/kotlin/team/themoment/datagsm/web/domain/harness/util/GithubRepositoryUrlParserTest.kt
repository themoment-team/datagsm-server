package team.themoment.datagsm.web.domain.harness.util

import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import team.themoment.datagsm.web.domain.harness.dto.internal.GithubRepositoryRef

class GithubRepositoryUrlParserTest :
    DescribeSpec({

        describe("GithubRepositoryUrlParser 클래스의") {
            describe("parse 메서드는") {

                context("owner/repo 형식의 GitHub URL이면") {
                    it("레포 정보를 반환해야 한다") {
                        val urls =
                            listOf(
                                "https://github.com/themoment-team/datagsm-server",
                                "http://github.com/themoment-team/datagsm-server/",
                                "https://www.github.com/themoment-team/datagsm-server.git",
                                "  github.com/themoment-team/datagsm-server  ",
                                "HTTPS://GitHub.com/themoment-team/datagsm-server",
                            )

                        val results = urls.map { GithubRepositoryUrlParser.parse(it) }

                        results.forEach { it shouldBe GithubRepositoryRef("themoment-team", "datagsm-server") }
                    }

                    it("점과 밑줄이 들어간 레포 이름도 인정해야 한다") {
                        val result = GithubRepositoryUrlParser.parse("https://github.com/acme/my_repo.v2")

                        result shouldBe GithubRepositoryRef("acme", "my_repo.v2")
                    }
                }

                context("레포를 특정할 수 없는 URL이면") {
                    it("null을 반환해야 한다") {
                        val urls =
                            listOf(
                                "https://github.com/themoment-team",
                                "https://github.com/themoment-team/datagsm-server/tree/master",
                                "https://github.com/themoment-team/datagsm-server?tab=readme",
                                "https://gitlab.com/themoment-team/datagsm-server",
                                "https://github.com.evil.com/themoment-team/datagsm-server",
                                "https://github.com/-bad/repo",
                                "https://github.com/acme/..",
                                "https://datagsm.kr",
                                "",
                            )

                        val results = urls.map { GithubRepositoryUrlParser.parse(it) }

                        results.forEach { it shouldBe null }
                    }
                }
            }

            describe("parseAll 메서드는") {
                context("같은 레포를 가리키는 URL과 잘못된 URL이 섞여 있으면") {
                    it("올바른 레포를 대소문자 구분 없이 한 번씩만 반환해야 한다") {
                        val urls =
                            listOf(
                                "https://github.com/acme/api",
                                "https://example.com",
                                "https://github.com/ACME/API.git",
                                "https://github.com/acme/web",
                            )

                        val results = GithubRepositoryUrlParser.parseAll(urls)

                        results shouldContainExactly
                            listOf(GithubRepositoryRef("acme", "api"), GithubRepositoryRef("acme", "web"))
                    }
                }
            }
        }
    })
