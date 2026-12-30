package team.themoment.datagsm.openapi.global.security.service

import io.github.bucket4j.BucketConfiguration
import io.github.bucket4j.distributed.BucketProxy
import io.github.bucket4j.distributed.proxy.RemoteBucketBuilder
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import team.themoment.datagsm.common.domain.auth.entity.ApiKey
import team.themoment.datagsm.common.global.data.ApiKeyEnvironment
import team.themoment.datagsm.openapi.global.security.service.impl.RateLimitServiceImpl
import java.util.UUID
import java.util.function.Supplier

class RateLimitServiceTest :
    DescribeSpec({

        describe("RateLimitService 클래스의") {

            lateinit var mockProxyManager: io.github.bucket4j.distributed.proxy.ProxyManager<String>

            beforeEach {
                mockProxyManager = mockk<io.github.bucket4j.distributed.proxy.ProxyManager<String>>(relaxed = true)
            }

            val testApiKey =
                ApiKey().apply {
                    id = 1L
                    value = UUID.randomUUID()
                    rateLimitCapacity = 100
                    rateLimitRefillTokens = 100
                    rateLimitRefillDurationSeconds = 60
                }

            describe("tryConsume 메서드는") {

                context("Rate limit이 비활성화되어 있을 때") {
                    it("항상 true를 반환해야 한다") {
                        val apiKeyEnvironment =
                            ApiKeyEnvironment(
                                expirationDays = 30,
                                renewalPeriodDays = 7,
                                adminExpirationDays = 365,
                                rateLimit =
                                    ApiKeyEnvironment.RateLimit(
                                        enabled = false,
                                        defaultCapacity = 100,
                                        defaultRefillTokens = 100,
                                        defaultRefillDurationSeconds = 60,
                                    ),
                            )
                        val rateLimitService = RateLimitServiceImpl(mockProxyManager, apiKeyEnvironment)
                        val result = rateLimitService.tryConsume(testApiKey)

                        result shouldBe true
                    }
                }

                context("Rate limit이 활성화되어 있을 때") {
                    it("ProxyManager를 통해 bucket을 생성하고 tryConsume을 호출해야 한다") {
                        val apiKeyEnvironment =
                            ApiKeyEnvironment(
                                expirationDays = 30,
                                renewalPeriodDays = 7,
                                adminExpirationDays = 365,
                                rateLimit =
                                    ApiKeyEnvironment.RateLimit(
                                        enabled = true,
                                        defaultCapacity = 100,
                                        defaultRefillTokens = 100,
                                        defaultRefillDurationSeconds = 60,
                                    ),
                            )
                        val rateLimitService = RateLimitServiceImpl(mockProxyManager, apiKeyEnvironment)
                        val result = rateLimitService.tryConsume(testApiKey)

                        result shouldBe false
                    }
                }
            }

            describe("getRemainingTokens 메서드는") {

                context("Rate limit이 활성화되어 있을 때") {
                    it("bucket을 통해 남은 토큰을 조회해야 한다") {
                        val apiKeyEnvironment =
                            ApiKeyEnvironment(
                                expirationDays = 30,
                                renewalPeriodDays = 7,
                                adminExpirationDays = 365,
                                rateLimit =
                                    ApiKeyEnvironment.RateLimit(
                                        enabled = true,
                                        defaultCapacity = 100,
                                        defaultRefillTokens = 100,
                                        defaultRefillDurationSeconds = 60,
                                    ),
                            )
                        val rateLimitService = RateLimitServiceImpl(mockProxyManager, apiKeyEnvironment)
                        val result = rateLimitService.getRemainingTokens(testApiKey)

                        result shouldBe 0L
                    }
                }
            }

            describe("getSecondsUntilRefill 메서드는") {

                context("Rate limit이 활성화되어 있을 때") {
                    it("bucket을 통해 리필까지 남은 시간을 조회해야 한다") {
                        val apiKeyEnvironment =
                            ApiKeyEnvironment(
                                expirationDays = 30,
                                renewalPeriodDays = 7,
                                adminExpirationDays = 365,
                                rateLimit =
                                    ApiKeyEnvironment.RateLimit(
                                        enabled = true,
                                        defaultCapacity = 100,
                                        defaultRefillTokens = 100,
                                        defaultRefillDurationSeconds = 60,
                                    ),
                            )
                        val rateLimitService = RateLimitServiceImpl(mockProxyManager, apiKeyEnvironment)
                        val result = rateLimitService.getSecondsUntilRefill(testApiKey)

                        result shouldBe 0L
                    }
                }
            }

            describe("tryConsumeAndReturnRemaining 메서드는") {

                context("Rate limit이 비활성화되어 있을 때") {
                    it("consumed=true, remainingTokens=capacity를 반환해야 한다") {
                        val apiKeyEnvironment =
                            ApiKeyEnvironment(
                                expirationDays = 30,
                                renewalPeriodDays = 7,
                                adminExpirationDays = 365,
                                rateLimit =
                                    ApiKeyEnvironment.RateLimit(
                                        enabled = false,
                                        defaultCapacity = 100,
                                        defaultRefillTokens = 100,
                                        defaultRefillDurationSeconds = 60,
                                    ),
                            )
                        val rateLimitService = RateLimitServiceImpl(mockProxyManager, apiKeyEnvironment)
                        val result = rateLimitService.tryConsumeAndReturnRemaining(testApiKey)

                        result.consumed shouldBe true
                        result.remainingTokens shouldBe 100L
                        result.secondsToWaitForRefill shouldBe 0L
                        result.rateLimitEnabled shouldBe false
                    }
                }

                context("Rate limit이 활성화되어 있을 때") {
                    it("토큰 충전까지 0.6초가 남으면 재시도 대기 시간을 1초로 올림한다") {
                        // Given
                        val apiKeyEnvironment =
                            ApiKeyEnvironment(
                                expirationDays = 30,
                                renewalPeriodDays = 7,
                                adminExpirationDays = 365,
                                rateLimit =
                                    ApiKeyEnvironment.RateLimit(
                                        enabled = true,
                                        defaultCapacity = 100,
                                        defaultRefillTokens = 100,
                                        defaultRefillDurationSeconds = 60,
                                    ),
                            )
                        val rateLimitService = RateLimitServiceImpl(mockProxyManager, apiKeyEnvironment)

                        val builder = mockk<RemoteBucketBuilder<String>>()
                        val bucket = mockk<BucketProxy>(relaxed = true)
                        every { mockProxyManager.builder() } returns builder
                        every { builder.build(any(), any<Supplier<BucketConfiguration>>()) } returns bucket
                        every { bucket.tryConsumeAndReturnRemaining(1).nanosToWaitForRefill } returns 600_000_000L

                        // When
                        val result = rateLimitService.tryConsumeAndReturnRemaining(testApiKey)

                        // Then
                        result.consumed shouldBe false
                        result.remainingTokens shouldBe 0L
                        result.secondsToWaitForRefill shouldBe 1L
                        result.rateLimitEnabled shouldBe true
                    }
                }
            }
        }
    })
