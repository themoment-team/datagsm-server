package team.themoment.datagsm.common.global.common.discord.request

import feign.Feign
import feign.Response
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldEndWith
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.springframework.cloud.openfeign.support.SpringMvcContract
import org.springframework.context.annotation.AnnotationConfigApplicationContext
import org.springframework.core.env.MapPropertySource
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.event.TransactionalEventListenerFactory
import org.springframework.transaction.support.AbstractPlatformTransactionManager
import org.springframework.transaction.support.DefaultTransactionStatus
import org.springframework.transaction.support.TransactionTemplate
import team.themoment.datagsm.common.global.common.discord.data.DiscordEmbed
import team.themoment.datagsm.common.global.common.discord.data.DiscordField
import team.themoment.datagsm.common.global.common.discord.data.DiscordWebhookPayload
import team.themoment.datagsm.common.global.thirdparty.feign.discord.DiscordWebhookClient
import java.net.URI

class DiscordAdminReviewListenerTest :
    DescribeSpec({
        val webhookUri = URI.create("https://discord.example.test/api/webhooks/test")
        val event =
            AdminReviewRequested.Project(
                AdminReviewRequested.Project.Type.MODIFICATION,
                "김학생",
                "DataGSM",
                "https://project.example",
                listOf("https://github.com/example/datagsm-web", "https://github.com/example/datagsm-server"),
            )
        val payload =
            DiscordWebhookPayload(
                embeds =
                    listOf(
                        DiscordEmbed(
                            title = "프로젝트 수정 신청 접수",
                            fields =
                                listOf(
                                    DiscordField("신청자", "김학생"),
                                    DiscordField("프로젝트", "DataGSM"),
                                    DiscordField("배포 URL", "[배포 페이지](https://project.example)"),
                                    DiscordField(
                                        "저장소",
                                        "[example/datagsm-web](https://github.com/example/datagsm-web)\n" +
                                            "[example/datagsm-server](https://github.com/example/datagsm-server)",
                                    ),
                                    DiscordField("신청 확인", "[심사 화면 열기](https://admin.example/project-reviews)"),
                                ),
                        ),
                    ),
                allowedMentions = mapOf("parse" to emptyList()),
            )
        val transaction = TransactionTemplate(ReviewTestTransactionManager())

        describe("DiscordAdminReviewListener 클래스의") {
            describe("handleReviewRequested 메서드는") {
                it("트랜잭션 커밋 이후 웹훅을 한 번 호출한다") {
                    val client = mockk<DiscordWebhookClient>()
                    val response = mockk<Response>(relaxUnitFun = true)
                    every { response.status() } returns 204
                    every { client.sendRequestNotification(webhookUri, payload) } returns response

                    withReviewListener(client, webhookUri.toString()) {
                        transaction.executeWithoutResult {
                            publishEvent(event)
                            verify(exactly = 0) { client.sendRequestNotification(any(), any()) }
                        }
                    }

                    verify(exactly = 1) { client.sendRequestNotification(webhookUri, payload) }
                }

                it("트랜잭션이 롤백되면 웹훅을 호출하지 않는다") {
                    val client = mockk<DiscordWebhookClient>()

                    withReviewListener(client, webhookUri.toString()) {
                        transaction.executeWithoutResult { status ->
                            publishEvent(event)
                            status.setRollbackOnly()
                        }
                    }

                    verify(exactly = 0) { client.sendRequestNotification(any(), any()) }
                }

                it("웹훅 전송이 실패해도 접수 결과를 반환한다") {
                    val client = mockk<DiscordWebhookClient>()
                    every { client.sendRequestNotification(webhookUri, payload) } throws IllegalStateException()

                    withReviewListener(client, webhookUri.toString()) {
                        val result =
                            transaction.execute {
                                publishEvent(event)
                                event.projectName
                            }

                        result shouldBe event.projectName
                    }

                    verify(exactly = 1) { client.sendRequestNotification(webhookUri, payload) }
                }

                it("신청 알림은 설정한 별도 웹훅으로 보내고 오류 상태를 그대로 처리한다") {
                    val client =
                        Feign
                            .builder()
                            .contract(SpringMvcContract())
                            .encoder { _, _, _ -> }
                            .errorDecoder { _, _ -> error("신청 알림은 공통 오류 디코더를 호출하면 안 됩니다") }
                            .client { request, _ ->
                                Response
                                    .builder()
                                    .request(request)
                                    .status(429)
                                    .headers(emptyMap())
                                    .build()
                            }.target(DiscordWebhookClient::class.java, "https://discord.example.test/api/webhooks/emergency")

                    client.sendRequestNotification(webhookUri, payload).use { response ->
                        response.request().url() shouldBe webhookUri.toString()
                        response.status() shouldBe 429
                    }
                }

                it("교사 가입 알림에 이름과 소속 부서, 승인 화면 링크를 담는다") {
                    val client = mockk<DiscordWebhookClient>()
                    val sent = slot<DiscordWebhookPayload>()
                    val response = mockk<Response>(relaxUnitFun = true)
                    every { response.status() } returns 204
                    every { client.sendRequestNotification(webhookUri, capture(sent)) } returns response

                    withReviewListener(client, webhookUri.toString()) {
                        transaction.executeWithoutResult {
                            publishEvent(AdminReviewRequested.TeacherSignup("김선생", "학년부"))
                        }
                    }

                    requireNotNull(sent.captured.embeds).single() shouldBe
                        DiscordEmbed(
                            title = "교사 가입 신청 접수",
                            fields =
                                listOf(
                                    DiscordField("신청자", "김선생"),
                                    DiscordField("소속 부서", "학년부"),
                                    DiscordField("신청 확인", "[심사 화면 열기](https://admin.example/teacher-approvals)"),
                                ),
                        )
                }

                it("저장소 링크가 필드 한도를 넘으면 일부를 생략하고 남은 개수를 표시한다") {
                    // Given
                    val client = mockk<DiscordWebhookClient>()
                    val sent = slot<DiscordWebhookPayload>()
                    val response = mockk<Response>(relaxUnitFun = true)
                    val repositories = List(20) { index -> "https://github.com/example/${"repository".repeat(8)}-$index" }
                    every { response.status() } returns 204
                    every { client.sendRequestNotification(webhookUri, capture(sent)) } returns response

                    // When
                    withReviewListener(client, webhookUri.toString()) {
                        transaction.executeWithoutResult {
                            publishEvent(event.copy(repositories = repositories))
                        }
                    }

                    // Then
                    val embed = requireNotNull(sent.captured.embeds).single()
                    val repositoryField = requireNotNull(embed.fields).single { it.name == "저장소" }.value
                    repositoryField.length shouldBeLessThanOrEqual 1024
                    repositoryField shouldEndWith "\n… 외 15개"
                }

                it("등록 신청 알림에 프로젝트 심사 화면 링크를 담는다") {
                    // Given
                    val client = mockk<DiscordWebhookClient>()
                    val sent = slot<DiscordWebhookPayload>()
                    val response = mockk<Response>(relaxUnitFun = true)
                    every { response.status() } returns 204
                    every { client.sendRequestNotification(webhookUri, capture(sent)) } returns response

                    // When
                    withReviewListener(client, webhookUri.toString()) {
                        transaction.executeWithoutResult {
                            publishEvent(event.copy(type = AdminReviewRequested.Project.Type.CREATION))
                        }
                    }

                    // Then
                    val embed = requireNotNull(sent.captured.embeds).single()
                    embed.title shouldBe "프로젝트 등록 신청 접수"
                    requireNotNull(embed.fields).single { it.name == "신청 확인" }.value shouldBe
                        "[심사 화면 열기](https://admin.example/project-reviews)"
                }

                it("삭제 신청 알림에 프로젝트 심사 링크를 사용하고 지원하지 않는 주소는 표시하지 않는다") {
                    val client = mockk<DiscordWebhookClient>()
                    val sent = slot<DiscordWebhookPayload>()
                    val response = mockk<Response>(relaxUnitFun = true)
                    every { response.status() } returns 204
                    every { client.sendRequestNotification(webhookUri, capture(sent)) } returns response

                    withReviewListener(client, webhookUri.toString()) {
                        transaction.executeWithoutResult {
                            publishEvent(
                                event.copy(
                                    type = AdminReviewRequested.Project.Type.DELETION,
                                    requesterName = "@everyone\n**김학생**",
                                    deploymentUrl = "ftp://project.example",
                                    repositories = emptyList(),
                                ),
                            )
                        }
                    }

                    val embed = requireNotNull(sent.captured.embeds).single()
                    embed.title shouldBe "프로젝트 삭제 신청 접수"
                    embed.fields shouldBe
                        listOf(
                            DiscordField("신청자", "@everyone \\*\\*김학생\\*\\*"),
                            DiscordField("프로젝트", "DataGSM"),
                            DiscordField("배포 URL", "미등록"),
                            DiscordField("저장소", "미등록"),
                            DiscordField("신청 확인", "[심사 화면 열기](https://admin.example/project-reviews)"),
                        )
                    sent.captured.allowedMentions shouldBe mapOf("parse" to emptyList<String>())
                }

                it("관리자 기본 주소가 비어 있으면 신청 확인 링크 없이 알림을 보낸다") {
                    // Given
                    val client = mockk<DiscordWebhookClient>()
                    val sent = slot<DiscordWebhookPayload>()
                    val response = mockk<Response>(relaxUnitFun = true)
                    every { response.status() } returns 204
                    every { client.sendRequestNotification(webhookUri, capture(sent)) } returns response

                    // When
                    withReviewListener(client, webhookUri.toString(), adminBaseUrl = "") {
                        transaction.executeWithoutResult {
                            publishEvent(event)
                        }
                    }

                    // Then
                    verify(exactly = 1) { client.sendRequestNotification(webhookUri, any()) }
                    val embed = requireNotNull(sent.captured.embeds).single()
                    val expected = requireNotNull(payload.embeds).single()
                    embed.fields shouldBe requireNotNull(expected.fields).filterNot { it.name == "신청 확인" }
                }
            }
        }
    })

private fun withReviewListener(
    client: DiscordWebhookClient,
    webhookUrl: String,
    adminBaseUrl: String = "https://admin.example",
    block: AnnotationConfigApplicationContext.() -> Unit,
) {
    AnnotationConfigApplicationContext().use { context ->
        context.environment.setActiveProfiles("stage")
        context.environment.propertySources.addFirst(
            MapPropertySource(
                "reviewWebhook",
                mapOf(
                    "spring.cloud.discord.webhook.request-url" to webhookUrl,
                    "spring.cloud.discord.webhook.admin-base-url" to adminBaseUrl,
                ),
            ),
        )
        context.beanFactory.registerSingleton("discordWebhookClient", client)
        context.register(DiscordAdminReviewListener::class.java, TransactionalEventListenerFactory::class.java)
        context.refresh()
        context.block()
    }
}

private class ReviewTestTransactionManager : AbstractPlatformTransactionManager() {
    override fun doGetTransaction(): Any = Any()

    override fun doBegin(
        transaction: Any,
        definition: TransactionDefinition,
    ) = Unit

    override fun doCommit(status: DefaultTransactionStatus) = Unit

    override fun doRollback(status: DefaultTransactionStatus) = Unit
}
