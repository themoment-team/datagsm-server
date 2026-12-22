package team.themoment.datagsm.web.domain.harness.util

import org.springframework.http.HttpStatus
import org.yaml.snakeyaml.LoaderOptions
import org.yaml.snakeyaml.Yaml
import org.yaml.snakeyaml.constructor.SafeConstructor
import org.yaml.snakeyaml.error.YAMLException
import team.themoment.datagsm.common.domain.harness.constant.HarnessDomain
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessManifest
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessManifestItem
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessSyncConfig
import team.themoment.datagsm.web.domain.harness.dto.internal.HarnessSyncOverride
import team.themoment.sdk.exception.ExpectedException
import team.themoment.sdk.logging.logger.logger

/**
 * `sync-manifest.yml`과 대상 레포의 `.harness/sync.yml`을 읽는다.
 * 동기화 엔진(`harness/scripts/list-installed-repos.py`)과 같은 YAML 1.1 규칙과 하위 호환 규칙을 따른다.
 */
object HarnessYamlParser {
    // 구형 exclude/include는 읽을 때 overrides로 바뀌므로 알려진 키로 본다
    private val SYNC_CONFIG_KEYS =
        setOf("enabled", "groups", "overrides", "base_branch", "branch_prefix", "language", "pr_label", "exclude", "include")

    fun parseManifest(source: String): HarnessManifest =
        try {
            val root = load(source) as? Map<*, *> ?: invalid("manifest root must be a mapping")
            val items =
                (root["items"] as? List<*> ?: invalid("manifest items must be a list"))
                    .map { toManifestItem(it as? Map<*, *> ?: invalid("manifest item must be a mapping")) }
            val duplicated = items.groupBy { it.id }.filterValues { it.size > 1 }.keys
            if (duplicated.isNotEmpty()) invalid("manifest has duplicated ids")
            HarnessManifest(items = items, defaults = stringList(root["defaults"], "defaults") ?: emptyList())
        } catch (e: IllegalArgumentException) {
            logger().error("Failed to parse harness manifest", e)
            throw ExpectedException("AI 하네스 원본 설정을 읽지 못했습니다.", HttpStatus.INTERNAL_SERVER_ERROR)
        }

    /** 파일이 없으면(null) 모든 값을 기본값으로 둔다 */
    fun parseSyncConfig(source: String?): HarnessSyncConfig {
        if (source == null) return HarnessSyncConfig()
        return try {
            val root =
                when (val loaded = load(source)) {
                    null -> emptyMap<Any?, Any?>()
                    is Map<*, *> -> loaded
                    else -> invalid("sync config root must be a mapping")
                }
            HarnessSyncConfig(
                // 엔진(config.get("enabled", True))과 같이 키가 없을 때만 켜짐으로 본다. `enabled:`처럼 값이 비어 있으면 꺼짐이다
                enabled = if ("enabled" in root) optional<Boolean>(root, "enabled") ?: false else true,
                groups = stringList(root["groups"], "groups"),
                overrides = overrides(root),
                baseBranch = optional<String>(root, "base_branch"),
                branchPrefix = optional<String>(root, "branch_prefix"),
                language = optional<String>(root, "language"),
                prLabel = optional<Boolean>(root, "pr_label"),
                extra = root.filterKeys { it !in SYNC_CONFIG_KEYS },
            )
        } catch (e: IllegalArgumentException) {
            logger().warn("Rejected invalid harness sync config {}", e.message)
            throw ExpectedException("동기화 설정 파일의 형식이 올바르지 않습니다.", HttpStatus.UNPROCESSABLE_ENTITY)
        }
    }

    private fun load(source: String): Any? =
        try {
            Yaml(SafeConstructor(LoaderOptions())).load<Any?>(source)
        } catch (e: YAMLException) {
            // SnakeYAML 메시지에 문제가 된 줄과 칸이 들어 있어 원인 메시지를 그대로 이어 붙인다
            throw IllegalArgumentException("YAML syntax error ${e.message}", e)
        }

    private fun toManifestItem(raw: Map<*, *>): HarnessManifestItem =
        HarnessManifestItem(
            id = required(raw, "id"),
            src = required(raw, "src"),
            dest = required(raw, "dest"),
            groups = stringList(raw["groups"], "groups") ?: invalid("manifest item groups are required"),
            // 누락과 오타는 CI의 validate-manifest.py가 막는다. 서버에서 실패시키면 manifest 실수 하나로 하네스 API 전체가 멈추므로 분류 없음으로 둔다
            domain = optional<String>(raw, "domain")?.let { HarnessDomain.from(it) },
        )

    private fun overrides(root: Map<*, *>): Map<String, HarnessSyncOverride> {
        val raw = root["overrides"] ?: emptyMap<Any?, Any?>()
        val parsed =
            (raw as? Map<*, *> ?: invalid("overrides must be a mapping")).entries.associate { (key, value) ->
                val id = key as? String ?: invalid("override key must be a string")
                id to
                    when (value) {
                        is Boolean -> HarnessSyncOverride.Toggle(value)
                        is String -> HarnessSyncOverride.Pin(value)
                        else -> invalid("override value must be a boolean or a version")
                    }
            }
        if (parsed.isNotEmpty() || !("exclude" in root || "include" in root)) return parsed

        // 구형 exclude/include 형식은 overrides가 비어 있을 때만 읽는다 (동기화 엔진과 같은 규칙)
        return buildMap {
            stringList(root["exclude"], "exclude")?.forEach { put(it, HarnessSyncOverride.Toggle(false)) }
            stringList(root["include"], "include")?.forEach { put(it, HarnessSyncOverride.Toggle(true)) }
        }
    }

    private fun required(
        raw: Map<*, *>,
        key: String,
    ): String = (raw[key] as? String)?.takeIf { it.isNotBlank() } ?: invalid("$key is required")

    private inline fun <reified T> optional(
        raw: Map<*, *>,
        key: String,
    ): T? =
        when (val value = raw[key]) {
            null -> null
            is T -> value
            else -> invalid("$key has an unexpected type")
        }

    private fun stringList(
        value: Any?,
        key: String,
    ): List<String>? =
        when (value) {
            null -> null
            is List<*> -> value.map { it as? String ?: invalid("$key must contain only strings") }
            else -> invalid("$key must be a list")
        }

    private fun invalid(reason: String): Nothing = throw IllegalArgumentException(reason)
}
