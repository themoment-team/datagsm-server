package team.themoment.datagsm.web.global.thirdparty.github

import io.jsonwebtoken.Jwts
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.springframework.http.HttpStatus
import team.themoment.datagsm.web.global.data.HarnessEnvironment
import team.themoment.datagsm.web.global.thirdparty.github.dto.GithubInstallationTokenApiResponse
import team.themoment.sdk.exception.ExpectedException
import java.security.KeyPairGenerator
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Base64
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.concurrent.thread

class GithubAppTokenProviderTest :
    DescribeSpec({

        class MutableClock(
            var now: Instant,
        ) : Clock() {
            override fun getZone(): ZoneId = ZoneOffset.UTC

            override fun withZone(zone: ZoneId?): Clock = this

            override fun instant(): Instant = now
        }

        val keyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val privateKeyPem =
            "-----BEGIN PRIVATE KEY-----\n" +
                Base64.getMimeEncoder().encodeToString(keyPair.private.encoded) +
                "\n-----END PRIVATE KEY-----"
        val configured =
            HarnessEnvironment(githubApp = HarnessEnvironment.GithubApp(id = "12345", privateKey = privateKeyPem))

        lateinit var mockGithubApiClient: GithubApiClient
        lateinit var clock: MutableClock
        lateinit var tokenProvider: GithubAppTokenProvider

        beforeEach {
            mockGithubApiClient = mockk<GithubApiClient>()
            clock = MutableClock(Instant.parse("2026-11-30T00:00:00Z"))
            tokenProvider = GithubAppTokenProvider(configured, mockGithubApiClient, clock)
        }

        describe("GithubAppTokenProvider 클래스의") {
            describe("getAppJwt 메서드는") {

                context("App 자격 증명이 설정되어 있으면") {
                    it("App ID를 발급자로 하는 RS256 JWT를 발급해야 한다") {
                        val token = tokenProvider.getAppJwt()

                        val claims =
                            Jwts
                                .parser()
                                .verifyWith(keyPair.public)
                                .clock { java.util.Date.from(clock.now) }
                                .build()
                                .parseSignedClaims(token)
                                .payload
                        claims.issuer shouldBe "12345"
                        claims.issuedAt.toInstant() shouldBe clock.now.minusSeconds(60)
                        claims.expiration.toInstant() shouldBe clock.now.plus(Duration.ofMinutes(9))
                    }

                    it("만료가 가깝지 않으면 같은 토큰을 다시 써야 한다") {
                        val first = tokenProvider.getAppJwt()
                        clock.now = clock.now.plus(Duration.ofMinutes(7))
                        val second = tokenProvider.getAppJwt()
                        clock.now = clock.now.plus(Duration.ofMinutes(2))
                        val third = tokenProvider.getAppJwt()

                        second shouldBe first
                        third shouldNotBe first
                    }
                }

                context("App 자격 증명이 설정되지 않았으면") {
                    it("서비스를 사용할 수 없다는 오류를 던져야 한다") {
                        val provider = GithubAppTokenProvider(HarnessEnvironment(), mockGithubApiClient, clock)

                        val exception = shouldThrow<ExpectedException> { provider.getAppJwt() }

                        exception.statusCode shouldBe HttpStatus.SERVICE_UNAVAILABLE
                    }
                }

                context("private key 형식이 잘못되었으면") {
                    it("서비스를 사용할 수 없다는 오류를 던져야 한다") {
                        val environment =
                            HarnessEnvironment(githubApp = HarnessEnvironment.GithubApp(id = "12345", privateKey = "broken"))
                        val provider = GithubAppTokenProvider(environment, mockGithubApiClient, clock)

                        val exception = shouldThrow<ExpectedException> { provider.getAppJwt() }

                        exception.statusCode shouldBe HttpStatus.SERVICE_UNAVAILABLE
                    }
                }
            }

            describe("getInstallationToken 메서드는") {

                context("같은 설치의 토큰을 여러 요청이 동시에 처음 요청하면") {
                    it("토큰을 한 번만 발급해야 한다") {
                        every { mockGithubApiClient.createInstallationToken(any(), 7L) } answers {
                            Thread.sleep(50)
                            GithubInstallationTokenApiResponse("ghs_once", clock.now.plus(Duration.ofHours(1)))
                        }

                        val tokens = ConcurrentLinkedQueue<String>()
                        val threads = (1..8).map { thread { tokens += tokenProvider.getInstallationToken(7L) } }
                        threads.forEach { it.join() }

                        tokens.toSet() shouldBe setOf("ghs_once")
                        verify(exactly = 1) { mockGithubApiClient.createInstallationToken(any(), 7L) }
                    }
                }

                context("설치 토큰을 처음 요청하면") {
                    it("App JWT로 토큰을 발급받고 만료 5분 전까지 다시 쓴다") {
                        every { mockGithubApiClient.createInstallationToken(any(), 7L) } returnsMany
                            listOf(
                                GithubInstallationTokenApiResponse("ghs_first", clock.now.plus(Duration.ofHours(1))),
                                GithubInstallationTokenApiResponse("ghs_second", clock.now.plus(Duration.ofHours(2))),
                            )

                        val first = tokenProvider.getInstallationToken(7L)
                        clock.now = clock.now.plus(Duration.ofMinutes(54))
                        val cached = tokenProvider.getInstallationToken(7L)
                        clock.now = clock.now.plus(Duration.ofMinutes(2))
                        val refreshed = tokenProvider.getInstallationToken(7L)

                        first shouldBe "ghs_first"
                        cached shouldBe "ghs_first"
                        refreshed shouldBe "ghs_second"
                        verify(exactly = 2) { mockGithubApiClient.createInstallationToken(any(), 7L) }
                    }
                }
            }
        }
    })
