package team.themoment.datagsm.common.domain.client.dto.request

import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import jakarta.validation.Validation

class RedirectUrlPatternTest :
    DescribeSpec({
        val validator = Validation.buildDefaultValidatorFactory().validator

        fun createReqDto(redirectUrl: String) =
            CreateClientReqDto(
                clientName = "client",
                serviceName = "service",
                scopes = setOf("datagsm:account_read"),
                redirectUrls = setOf(redirectUrl),
            )

        fun messagesOf(redirectUrl: String) = validator.validate(createReqDto(redirectUrl)).map { it.message }

        describe("CreateClientReqDto 클래스의") {
            describe("redirectUrls 검증은") {
                context("쿼리가 없거나 code·state·error가 아닌 쿼리만 있는 주소일 때") {
                    it("통과해야 한다") {
                        listOf(
                            "https://example.com/callback",
                            "https://example.com/callback?app=1",
                            "https://example.com/callback?errors=1&codex=2",
                            "http://localhost:3000/callback",
                        ).forEach { messagesOf(it).shouldBeEmpty() }
                    }
                }

                context("fragment(#)가 포함된 주소일 때") {
                    it("거부해야 한다") {
                        messagesOf("https://example.com/callback#/done") shouldBe listOf(RedirectUrlPattern.MESSAGE)
                    }
                }

                context("code·state·error 쿼리 파라미터가 포함된 주소일 때") {
                    it("거부해야 한다") {
                        listOf(
                            "https://example.com/callback?code=abc",
                            "https://example.com/callback?app=1&state=xyz",
                            "https://example.com/callback?error",
                            "https://example.com/callback?error&app=1",
                        ).forEach { messagesOf(it) shouldBe listOf(RedirectUrlPattern.MESSAGE) }
                    }
                }
            }
        }

        describe("ModifyClientReqDto 클래스의") {
            describe("redirectUrls 검증은") {
                context("fragment(#)가 포함된 주소일 때") {
                    it("거부해야 한다") {
                        val reqDto = ModifyClientReqDto(redirectUrls = setOf("https://example.com/callback#x"))

                        validator.validate(reqDto).map { it.message } shouldBe listOf(RedirectUrlPattern.MESSAGE)
                    }
                }
            }
        }
    })
