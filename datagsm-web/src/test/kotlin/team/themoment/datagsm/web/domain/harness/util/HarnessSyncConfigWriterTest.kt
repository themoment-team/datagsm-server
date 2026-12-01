package team.themoment.datagsm.web.domain.harness.util

import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessSyncConfig
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessSyncOverride

class HarnessSyncConfigWriterTest :
    DescribeSpec({

        describe("HarnessSyncConfigWriter 클래스의") {
            describe("write 메서드는") {

                context("모든 값이 있는 설정이면") {
                    it("정해진 키 순서와 정렬된 override로 써야 한다") {
                        val config =
                            HarnessSyncConfig(
                                enabled = true,
                                groups = listOf("claude", "codex"),
                                overrides =
                                    mapOf(
                                        "codex/skills/test" to HarnessSyncOverride.Toggle(false),
                                        "claude/skills/git-commit" to HarnessSyncOverride.Pin("v1"),
                                        "claude/hooks/logging" to HarnessSyncOverride.Toggle(true),
                                    ),
                                baseBranch = "develop",
                                branchPrefix = "update/",
                                language = "ko",
                                prLabel = false,
                            )

                        val result = HarnessSyncConfigWriter.write(config)

                        result shouldBe
                            """
                            enabled: true
                            groups:
                              - claude
                              - codex
                            base_branch: develop
                            branch_prefix: update/
                            language: ko
                            pr_label: false
                            overrides:
                              claude/hooks/logging: true
                              claude/skills/git-commit: v1
                              codex/skills/test: false

                            """.trimIndent()
                    }
                }

                context("값이 없는 키와 빈 그룹이 있으면") {
                    it("없는 키는 생략하고 빈 그룹은 빈 목록으로 써야 한다") {
                        val result = HarnessSyncConfigWriter.write(HarnessSyncConfig(enabled = false, groups = emptyList()))

                        result shouldBe "enabled: false\ngroups: []\n"
                    }
                }

                context("서버가 모르는 최상위 키가 있는 파일을 읽어 다시 쓰면") {
                    it("모르는 키를 값 그대로 남기고 구형 exclude는 overrides로 바꿔 써야 한다") {
                        val source =
                            """
                            # 주석은 남지 않는다
                            groups: [claude]
                            exclude: [a]
                            future_option:
                              mode: strict
                              retries: 3
                            """.trimIndent()

                        val result = HarnessSyncConfigWriter.write(HarnessYamlParser.parseSyncConfig(source))

                        result shouldBe
                            """
                            enabled: true
                            groups:
                              - claude
                            overrides:
                              a: false
                            future_option:
                              mode: strict
                              retries: 3

                            """.trimIndent()
                    }
                }

                context("쓴 내용을 다시 읽으면") {
                    it("같은 설정이어야 한다") {
                        val config =
                            HarnessSyncConfig(
                                groups = listOf("claude"),
                                overrides = mapOf("a" to HarnessSyncOverride.Pin("v2"), "b" to HarnessSyncOverride.Toggle(false)),
                                baseBranch = "develop",
                            )

                        val result = HarnessYamlParser.parseSyncConfig(HarnessSyncConfigWriter.write(config))

                        result shouldBe config
                    }
                }
            }
        }
    })
