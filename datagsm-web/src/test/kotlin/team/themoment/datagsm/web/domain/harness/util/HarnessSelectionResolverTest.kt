package team.themoment.datagsm.web.domain.harness.util

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.maps.shouldContainExactly
import io.kotest.matchers.shouldBe
import org.springframework.http.HttpStatus
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessManifest
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessManifestItem
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessSyncConfig
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessSyncOverride
import team.themoment.sdk.exception.ExpectedException

class HarnessSelectionResolverTest :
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
                        item("codex/skills/test", "codex"),
                        item("claude/hooks/logging"),
                    ),
                defaults = listOf("claude", "codex"),
            )

        describe("HarnessSelectionResolver 클래스의") {
            describe("resolveSelectedItemIds 메서드는") {

                context("설정 파일이 없으면") {
                    it("기본 그룹의 항목을 manifest 순서대로 반환해야 한다") {
                        val result = HarnessSelectionResolver.resolveSelectedItemIds(manifest, HarnessSyncConfig())

                        result shouldContainExactly listOf("claude/skills/git-commit", "claude/skills/test", "codex/skills/test")
                    }
                }

                context("그룹과 override가 함께 있으면") {
                    it("override로 그룹 결과를 더하고 빼야 한다") {
                        val config =
                            HarnessSyncConfig(
                                groups = listOf("claude"),
                                overrides =
                                    mapOf(
                                        "claude/skills/test" to HarnessSyncOverride.Toggle(false),
                                        "claude/hooks/logging" to HarnessSyncOverride.Toggle(true),
                                        "unknown/item" to HarnessSyncOverride.Toggle(true),
                                    ),
                            )

                        val result = HarnessSelectionResolver.resolveSelectedItemIds(manifest, config)

                        result shouldContainExactly listOf("claude/skills/git-commit", "claude/hooks/logging")
                    }
                }

                context("버전 고정 override가 있으면") {
                    it("있는 버전은 그룹 밖이어도 받고, 없는 버전은 무시해야 한다") {
                        val config =
                            HarnessSyncConfig(
                                groups = emptyList(),
                                overrides =
                                    mapOf(
                                        "claude/skills/git-commit" to HarnessSyncOverride.Pin("v1"),
                                        "claude/skills/test" to HarnessSyncOverride.Pin("v9"),
                                    ),
                            )

                        val result = HarnessSelectionResolver.resolveSelectedItemIds(manifest, config)

                        result shouldContainExactly listOf("claude/skills/git-commit")
                    }
                }
            }

            describe("findStaleOverrideIds 메서드는") {
                context("없는 항목이나 없는 버전을 가리키는 override가 있으면") {
                    it("그 id를 정렬해 반환해야 한다") {
                        val config =
                            HarnessSyncConfig(
                                overrides =
                                    mapOf(
                                        "removed/item" to HarnessSyncOverride.Toggle(true),
                                        "claude/skills/test" to HarnessSyncOverride.Pin("v9"),
                                        "claude/skills/git-commit" to HarnessSyncOverride.Pin("v1"),
                                    ),
                            )

                        val result = HarnessSelectionResolver.findStaleOverrideIds(manifest, config)

                        result shouldContainExactly listOf("claude/skills/test", "removed/item")
                    }
                }
            }

            describe("applySelection 메서드는") {

                context("그룹으로 받는 항목을 해제하고 그룹 밖 항목을 고르면") {
                    it("필요한 override만 남기고 다른 설정은 유지해야 한다") {
                        val config =
                            HarnessSyncConfig(
                                groups = listOf("claude"),
                                baseBranch = "develop",
                                language = "ko",
                                overrides = mapOf("removed/item" to HarnessSyncOverride.Toggle(true)),
                            )

                        val result =
                            HarnessSelectionResolver.applySelection(
                                manifest,
                                config,
                                selectedItemIds = listOf("claude/skills/git-commit", "claude/hooks/logging"),
                                enabled = true,
                            )

                        result.groups shouldBe listOf("claude")
                        result.baseBranch shouldBe "develop"
                        result.language shouldBe "ko"
                        result.overrides shouldContainExactly
                            mapOf(
                                "claude/skills/test" to HarnessSyncOverride.Toggle(false),
                                "claude/hooks/logging" to HarnessSyncOverride.Toggle(true),
                            )
                        HarnessSelectionResolver.resolveSelectedItemIds(manifest, result) shouldContainExactly
                            listOf("claude/skills/git-commit", "claude/hooks/logging")
                    }
                }

                context("버전 고정된 항목이 계속 선택되어 있으면") {
                    it("버전 고정을 유지해야 한다") {
                        val config =
                            HarnessSyncConfig(
                                groups = listOf("claude"),
                                overrides = mapOf("claude/skills/git-commit" to HarnessSyncOverride.Pin("v1")),
                            )

                        val result =
                            HarnessSelectionResolver.applySelection(
                                manifest,
                                config,
                                selectedItemIds = listOf("claude/skills/git-commit", "claude/skills/test"),
                                enabled = true,
                            )

                        result.overrides shouldContainExactly
                            mapOf("claude/skills/git-commit" to HarnessSyncOverride.Pin("v1"))
                    }
                }

                context("설정 파일이 없던 레포면") {
                    it("그룹 키를 쓰지 않고 기본 그룹 기준으로 override를 만들어야 한다") {
                        val result =
                            HarnessSelectionResolver.applySelection(
                                manifest,
                                HarnessSyncConfig(),
                                selectedItemIds = listOf("claude/skills/git-commit", "claude/skills/test"),
                                enabled = false,
                            )

                        result.enabled shouldBe false
                        result.groups shouldBe null
                        result.overrides shouldContainExactly mapOf("codex/skills/test" to HarnessSyncOverride.Toggle(false))
                    }
                }

                context("그룹 키가 없던 레포에서 모든 항목을 해제하면") {
                    it("기본 그룹에 기대지 않도록 그룹을 빈 목록으로 명시해야 한다") {
                        val result =
                            HarnessSelectionResolver.applySelection(manifest, HarnessSyncConfig(), emptyList(), enabled = true)

                        result.groups shouldBe emptyList()
                        result.overrides shouldBe emptyMap()
                        HarnessSelectionResolver.resolveSelectedItemIds(manifest, result) shouldBe emptyList()
                    }
                }

                context("자동으로 받을 그룹을 바꾸면") {
                    it("그룹을 그 값으로 쓰고 바뀐 그룹 기준으로 override를 만들어야 한다") {
                        val result =
                            HarnessSelectionResolver.applySelection(
                                manifest,
                                HarnessSyncConfig(groups = listOf("claude")),
                                selectedItemIds = listOf("codex/skills/test", "claude/skills/git-commit"),
                                enabled = true,
                                groups = listOf("codex", "codex"),
                            )

                        result.groups shouldBe listOf("codex")
                        result.overrides shouldContainExactly
                            mapOf("claude/skills/git-commit" to HarnessSyncOverride.Toggle(true))
                        HarnessSelectionResolver.resolveSelectedItemIds(manifest, result) shouldContainExactly
                            listOf("claude/skills/git-commit", "codex/skills/test")
                    }
                }

                context("그룹을 빈 목록으로 주면") {
                    it("고른 항목만 받는 고정 선택이 되어야 한다") {
                        val result =
                            HarnessSelectionResolver.applySelection(
                                manifest,
                                HarnessSyncConfig(),
                                selectedItemIds = listOf("claude/skills/test"),
                                enabled = true,
                                groups = emptyList(),
                            )

                        result.groups shouldBe emptyList()
                        result.overrides shouldContainExactly mapOf("claude/skills/test" to HarnessSyncOverride.Toggle(true))
                        HarnessSelectionResolver.resolveSelectedItemIds(manifest, result) shouldContainExactly
                            listOf("claude/skills/test")
                    }
                }

                context("기본 그룹을 따르던 레포에 같은 그룹을 주면") {
                    it("그룹 키를 새로 쓰지 않고 기본 그룹을 계속 따라야 한다") {
                        val result =
                            HarnessSelectionResolver.applySelection(
                                manifest,
                                HarnessSyncConfig(),
                                selectedItemIds = listOf("claude/skills/git-commit", "claude/skills/test", "codex/skills/test"),
                                enabled = true,
                                groups = listOf("codex", "claude"),
                            )

                        result shouldBe HarnessSyncConfig()
                    }
                }

                context("manifest에 없는 그룹이 포함되어 있으면") {
                    it("잘못된 요청 오류를 던져야 한다") {
                        val exception =
                            shouldThrow<ExpectedException> {
                                HarnessSelectionResolver.applySelection(
                                    manifest,
                                    HarnessSyncConfig(),
                                    selectedItemIds = emptyList(),
                                    enabled = true,
                                    groups = listOf("claude", "unknown"),
                                )
                            }

                        exception.statusCode shouldBe HttpStatus.BAD_REQUEST
                    }
                }

                context("manifest에서 사라졌지만 레포 설정에 이미 있는 그룹을 다시 주면") {
                    it("그 그룹을 그대로 받아야 한다") {
                        val result =
                            HarnessSelectionResolver.applySelection(
                                manifest,
                                HarnessSyncConfig(groups = listOf("claude", "legacy")),
                                selectedItemIds = listOf("claude/skills/git-commit", "claude/skills/test"),
                                enabled = true,
                                groups = listOf("claude", "legacy"),
                            )

                        result.groups shouldBe listOf("claude", "legacy")
                    }
                }

                context("manifest와 대상 설정에 없는 그룹이 허용 그룹에 있으면") {
                    it("그 그룹을 그대로 받아야 한다") {
                        val result =
                            HarnessSelectionResolver.applySelection(
                                manifest,
                                HarnessSyncConfig(groups = listOf("claude")),
                                selectedItemIds = listOf("claude/skills/git-commit", "claude/skills/test"),
                                enabled = true,
                                groups = listOf("claude", "legacy"),
                                knownGroups = listOf("claude", "legacy"),
                            )

                        result.groups shouldBe listOf("claude", "legacy")
                    }
                }

                context("항목을 모두 해제하고 받는 그룹은 그대로 주면") {
                    it("그룹을 유지하고 해제한 항목만 받지 않아야 한다") {
                        val result =
                            HarnessSelectionResolver.applySelection(
                                manifest,
                                HarnessSyncConfig(groups = listOf("claude")),
                                selectedItemIds = emptyList(),
                                enabled = true,
                                groups = listOf("claude"),
                            )

                        result.groups shouldBe listOf("claude")
                        result.overrides shouldContainExactly
                            mapOf(
                                "claude/skills/git-commit" to HarnessSyncOverride.Toggle(false),
                                "claude/skills/test" to HarnessSyncOverride.Toggle(false),
                            )
                        HarnessSelectionResolver.resolveSelectedItemIds(manifest, result) shouldBe emptyList()
                    }
                }

                context("선택할 수 없는 항목이 포함되어 있으면") {
                    it("잘못된 요청 오류를 던져야 한다") {
                        listOf("unknown/item", "claude/skills/git-commit@v1").forEach { itemId ->
                            val exception =
                                shouldThrow<ExpectedException> {
                                    HarnessSelectionResolver.applySelection(manifest, HarnessSyncConfig(), listOf(itemId), true)
                                }
                            exception.statusCode shouldBe HttpStatus.BAD_REQUEST
                        }
                    }
                }
            }
        }
    })
