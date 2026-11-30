package team.themoment.datagsm.web.domain.harness.support

import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldNotBeEmpty
import jakarta.validation.Validation
import team.themoment.datagsm.common.domain.harness.dto.request.CreateHarnessConfigPullRequestReqDto

class HarnessBranchNameValidationTest :
    DescribeSpec({

        val validator = Validation.buildDefaultValidatorFactory().validator

        fun violations(baseBranch: String?) =
            validator.validate(CreateHarnessConfigPullRequestReqDto(enabled = true, selectedItemIds = emptyList(), baseBranch = baseBranch))

        describe("CreateHarnessConfigPullRequestReqDto 클래스의") {
            describe("baseBranch 검증은") {
                context("일반적인 브랜치 이름이면") {
                    it("통과해야 한다") {
                        listOf(null, "main", "develop", "release/v1.2", "feature/add-login_2", "hotfix/ISSUE-12").forEach {
                            violations(it).shouldBeEmpty()
                        }
                    }
                }

                context("API 경로를 바꿀 수 있거나 git이 허용하지 않는 이름이면") {
                    it("거부해야 한다") {
                        listOf(
                            "../../other-repo/git/refs/heads/main",
                            "feature/../main",
                            "/main",
                            "main/",
                            "feature//x",
                            "-main",
                            ".hidden",
                            "feature/.hidden",
                            "main.lock",
                            "main.",
                            "main?ref=x",
                            "main#x",
                            "main branch",
                            "한글브랜치",
                            "",
                        ).forEach { violations(it).shouldNotBeEmpty() }
                    }
                }
            }
        }
    })
