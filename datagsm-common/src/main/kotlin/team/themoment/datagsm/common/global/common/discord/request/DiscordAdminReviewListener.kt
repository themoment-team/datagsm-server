package team.themoment.datagsm.common.global.common.discord.request

import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Profile
import org.springframework.scheduling.annotation.Async
import org.springframework.stereotype.Component
import org.springframework.transaction.event.TransactionPhase
import org.springframework.transaction.event.TransactionalEventListener
import team.themoment.datagsm.common.global.common.discord.data.DiscordEmbed
import team.themoment.datagsm.common.global.common.discord.data.DiscordField
import team.themoment.datagsm.common.global.common.discord.data.DiscordWebhookPayload
import team.themoment.datagsm.common.global.thirdparty.feign.discord.DiscordWebhookClient
import team.themoment.sdk.logging.logger.logger
import java.net.URI

@Profile("stage", "prod")
@Component
class DiscordAdminReviewListener(
    private val discordWebhookClient: DiscordWebhookClient,
    @param:Value($$"${spring.cloud.discord.webhook.request-url:}") private val webhookUrl: String,
    @param:Value($$"${spring.cloud.discord.webhook.admin-base-url:}") private val adminBaseUrl: String,
    @param:Value($$"${spring.cloud.discord.webhook.project-deletion-review-url:}") private val projectDeletionReviewUrl: String,
) {
    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    fun handleReviewRequested(event: AdminReviewRequested) {
        if (webhookUrl.isBlank()) return

        try {
            val payload = createPayload(event)
            // Feign's shared error decoder logs request URLs, which contain the webhook token.
            discordWebhookClient.sendRequestNotification(URI.create(webhookUrl), payload).use { response ->
                if (response.status() !in 200..299) {
                    logger().warn("Failed to send Discord review notification with status {}", response.status())
                }
            }
        } catch (ex: Exception) {
            logger().warn("Failed to send Discord review notification with error type {}", ex.javaClass.simpleName)
        }
    }

    private fun createPayload(event: AdminReviewRequested): DiscordWebhookPayload {
        val fields = mutableListOf(DiscordField("신청자", event.requesterName.escapeMarkdown()))
        val reviewUrl =
            when (event) {
                is AdminReviewRequested.TeacherSignup -> {
                    fields.add(DiscordField("소속 부서", event.department.escapeMarkdown()))
                    adminPage("/teacher-approvals")
                }
                is AdminReviewRequested.Project -> {
                    fields.add(DiscordField("프로젝트", event.projectName.escapeMarkdown()))
                    fields.add(DiscordField("배포 URL", httpUri(event.deploymentUrl)?.link("배포 페이지") ?: "미등록"))
                    fields.add(DiscordField("저장소", repositoryLinks(event.repositories)))
                    if (event.type == AdminReviewRequested.Project.Type.DELETION) {
                        projectDeletionReviewUrl
                    } else {
                        adminPage("/projects/requests")
                    }
                }
            }
        httpUri(reviewUrl)?.link("심사 화면 열기")?.let { fields.add(DiscordField("신청 확인", it)) }
        val title =
            when (event) {
                is AdminReviewRequested.TeacherSignup -> "교사 가입 신청 접수"
                is AdminReviewRequested.Project -> event.type.title
            }
        return DiscordWebhookPayload
            .embedMessage(DiscordEmbed(title = title, fields = fields))
            .copy(allowedMentions = mapOf("parse" to emptyList()))
    }

    private fun adminPage(path: String): String? {
        val baseUrl = adminBaseUrl.trim().trimEnd('/')
        return baseUrl.takeIf { it.isNotEmpty() }?.let { "$it$path" }
    }

    private fun repositoryLinks(urls: List<String>): String {
        val links =
            urls.mapNotNull { url ->
                httpUri(url)?.let { uri ->
                    val path = uri.path.orEmpty().trim('/')
                    val label =
                        path
                            .split('/')
                            .takeLast(2)
                            .joinToString("/")
                            .ifEmpty { uri.host }
                    uri.link(label.take(80).escapeMarkdown())
                }
            }
        if (links.isEmpty()) return "미등록"

        return buildString {
            for ((index, link) in links.withIndex()) {
                if (length + link.length > 990) {
                    append("… 외 ${links.size - index}개")
                    break
                }
                appendLine(link)
            }
        }.trimEnd()
    }

    private fun httpUri(value: String?): URI? =
        value?.trim()?.let { runCatching { URI(it) }.getOrNull() }?.takeIf {
            it.scheme?.lowercase() in setOf("http", "https") && it.host != null && it.userInfo == null
        }

    private fun URI.link(label: String): String? {
        val destination = toString().replace("(", "%28").replace(")", "%29")
        return "[$label]($destination)".takeIf { it.length <= 980 }
    }

    private fun String.escapeMarkdown(): String =
        buildString {
            for (character in this@escapeMarkdown.trim().replace(Regex("\\s+"), " ")) {
                if (character in "\\\\`*_~|<>#[]()") append('\\')
                append(character)
            }
        }.ifEmpty { "미등록" }
}
