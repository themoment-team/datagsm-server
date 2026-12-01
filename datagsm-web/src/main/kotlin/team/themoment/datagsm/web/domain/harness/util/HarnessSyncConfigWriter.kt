package team.themoment.datagsm.web.domain.harness.util

import org.yaml.snakeyaml.DumperOptions
import org.yaml.snakeyaml.Yaml
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessSyncConfig
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessSyncOverride

/**
 * `.harness/sync.yml` 내용을 만든다. 값이 없는 키는 쓰지 않아 동기화 엔진의 기본값을 따르게 하고,
 * override는 id 순으로 정렬해 같은 설정이면 항상 같은 파일이 나오게 한다.
 * 서버가 모르는 최상위 키는 뒤에 그대로 붙이지만, 원래 파일의 주석과 키 순서는 보존하지 않는다.
 */
object HarnessSyncConfigWriter {
    // Yaml 인스턴스는 스레드 안전하지 않아 호출마다 만든다
    private fun yaml(): Yaml =
        Yaml(
            DumperOptions().apply {
                defaultFlowStyle = DumperOptions.FlowStyle.BLOCK
                indent = 2
                indicatorIndent = 2
                indentWithIndicator = true
                width = Int.MAX_VALUE
            },
        )

    fun write(config: HarnessSyncConfig): String {
        val document =
            buildMap<Any?, Any?> {
                put("enabled", config.enabled)
                config.groups?.let { put("groups", it) }
                config.baseBranch?.let { put("base_branch", it) }
                config.branchPrefix?.let { put("branch_prefix", it) }
                config.language?.let { put("language", it) }
                config.prLabel?.let { put("pr_label", it) }
                if (config.overrides.isNotEmpty()) {
                    put(
                        "overrides",
                        config.overrides.toSortedMap().mapValues { (_, override) ->
                            when (override) {
                                is HarnessSyncOverride.Toggle -> override.selected
                                is HarnessSyncOverride.Pin -> override.version
                            }
                        },
                    )
                }
                putAll(config.extra)
            }
        return yaml().dump(document)
    }
}
