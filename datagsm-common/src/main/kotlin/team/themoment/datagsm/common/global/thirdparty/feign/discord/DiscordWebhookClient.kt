package team.themoment.datagsm.common.global.thirdparty.feign.discord

import feign.Response
import org.springframework.cloud.openfeign.FeignClient
import org.springframework.context.annotation.Profile
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import team.themoment.datagsm.common.global.common.discord.data.DiscordWebhookPayload
import java.net.URI

@Profile("stage", "prod")
@FeignClient(
    name = "discord-webhook",
    url = $$"${spring.cloud.discord.webhook.url}",
)
interface DiscordWebhookClient {
    @PostMapping(
        consumes = ["application/json"],
    )
    fun sendMessage(
        @RequestBody payload: DiscordWebhookPayload,
    )

    @PostMapping(consumes = ["application/json"])
    fun sendRequestNotification(
        webhookUri: URI,
        @RequestBody payload: DiscordWebhookPayload,
    ): Response
}
