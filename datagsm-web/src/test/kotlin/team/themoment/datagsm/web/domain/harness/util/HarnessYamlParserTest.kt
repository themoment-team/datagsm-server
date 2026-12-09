package team.themoment.datagsm.web.domain.harness.util

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.maps.shouldContainExactly
import io.kotest.matchers.shouldBe
import org.springframework.http.HttpStatus
import team.themoment.datagsm.common.domain.harness.constant.HarnessDomain
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessSyncConfig
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessSyncOverride
import team.themoment.sdk.exception.ExpectedException

class HarnessYamlParserTest :
    DescribeSpec({

        describe("HarnessYamlParser 클래스의") {
            describe("parseManifest 메서드는") {

                context("올바른 manifest가 주어지면") {
                    it("항목과 기본 그룹을 읽어야 한다") {
                        val source =
                            """
                            items:
                              - id: claude/skills/git-commit
                                src: .claude/skills/git-commit/
                                dest: .claude/skills/git-commit/
                                groups: [claude]
                                domain: common
                              - id: claude/skills/git-commit@v1
                                src: .claude/skills/_archive/git-commit/v1/
                                dest: .claude/skills/git-commit/
                                groups: []
                              - id: claude/hooks/logging
                                src: .claude/hooks/modules/logging/
                                dest: .claude/hooks/modules/logging/
                                groups: []
                            defaults:
                              - claude
                            deletions:
                              - dest: .claude/skills/old/
                            """.trimIndent()

                        val manifest = HarnessYamlParser.parseManifest(source)

                        manifest.defaults shouldContainExactly listOf("claude")
                        manifest.items.map { it.id } shouldContainExactly
                            listOf("claude/skills/git-commit", "claude/skills/git-commit@v1", "claude/hooks/logging")
                        manifest.items[0].domain shouldBe HarnessDomain.COMMON
                        manifest.items[2].domain shouldBe null
                        manifest.selectableItems.map { it.id } shouldContainExactly
                            listOf("claude/skills/git-commit", "claude/hooks/logging")
                        manifest.hasVersion("claude/skills/git-commit", "v1") shouldBe true
                    }
                }

                context("id가 중복된 manifest가 주어지면") {
                    it("서버 오류를 던져야 한다") {
                        val source =
                            """
                            items:
                              - { id: a, src: a/, dest: a/, groups: [] }
                              - { id: a, src: b/, dest: b/, groups: [] }
                            """.trimIndent()

                        val exception = shouldThrow<ExpectedException> { HarnessYamlParser.parseManifest(source) }

                        exception.statusCode shouldBe HttpStatus.INTERNAL_SERVER_ERROR
                    }
                }

                context("groups가 없는 항목이 있으면") {
                    it("서버 오류를 던져야 한다") {
                        val source = "items:\n  - { id: a, src: a/, dest: a/ }\n"

                        val exception = shouldThrow<ExpectedException> { HarnessYamlParser.parseManifest(source) }

                        exception.statusCode shouldBe HttpStatus.INTERNAL_SERVER_ERROR
                    }
                }
            }

            describe("parseSyncConfig 메서드는") {

                context("설정 파일이 없으면") {
                    it("기본 설정을 반환해야 한다") {
                        HarnessYamlParser.parseSyncConfig(null) shouldBe HarnessSyncConfig()
                    }
                }

                context("주석만 있는 설정 파일이면") {
                    it("기본 설정을 반환해야 한다") {
                        HarnessYamlParser.parseSyncConfig("# comment only\n") shouldBe HarnessSyncConfig()
                    }
                }

                context("enabled 키만 있고 값이 비어 있으면") {
                    it("동기화 엔진처럼 꺼진 것으로 읽어야 한다") {
                        HarnessYamlParser.parseSyncConfig("enabled:\n").enabled shouldBe false
                    }
                }

                context("모든 키가 있는 설정이면") {
                    it("값을 그대로 읽어야 한다") {
                        val source =
                            """
                            enabled: false
                            groups: [claude, codex]
                            base_branch: develop
                            branch_prefix: update/
                            language: ko
                            pr_label: false
                            overrides:
                              claude/skills/git-commit: v1
                              claude/hooks/logging: true
                              codex/skills/test: false
                            """.trimIndent()

                        val config = HarnessYamlParser.parseSyncConfig(source)

                        config.enabled shouldBe false
                        config.groups shouldBe listOf("claude", "codex")
                        config.baseBranch shouldBe "develop"
                        config.branchPrefix shouldBe "update/"
                        config.language shouldBe "ko"
                        config.prLabel shouldBe false
                        config.overrides shouldContainExactly
                            mapOf(
                                "claude/skills/git-commit" to HarnessSyncOverride.Pin("v1"),
                                "claude/hooks/logging" to HarnessSyncOverride.Toggle(true),
                                "codex/skills/test" to HarnessSyncOverride.Toggle(false),
                            )
                    }
                }

                context("구형 exclude/include만 있는 설정이면") {
                    it("override로 바꿔 읽어야 한다") {
                        val config = HarnessYamlParser.parseSyncConfig("exclude: [a]\ninclude: [b]\n")

                        config.overrides shouldContainExactly
                            mapOf("a" to HarnessSyncOverride.Toggle(false), "b" to HarnessSyncOverride.Toggle(true))
                    }
                }

                context("overrides와 exclude가 함께 있으면") {
                    it("동기화 엔진처럼 overrides만 읽어야 한다") {
                        val config = HarnessYamlParser.parseSyncConfig("overrides:\n  a: true\nexclude: [b]\n")

                        config.overrides shouldContainExactly mapOf("a" to HarnessSyncOverride.Toggle(true))
                    }
                }

                context("형식이 잘못된 설정이면") {
                    it("처리할 수 없는 설정 오류를 던져야 한다") {
                        val sources =
                            listOf(
                                "groups: claude\n",
                                "enabled: maybe\n",
                                "overrides:\n  a: 1\n",
                                "- just\n- a list\n",
                                "groups: [claude\n",
                            )

                        sources.forEach { source ->
                            val exception = shouldThrow<ExpectedException> { HarnessYamlParser.parseSyncConfig(source) }
                            exception.statusCode shouldBe HttpStatus.UNPROCESSABLE_ENTITY
                        }
                    }
                }
            }
        }
    })
