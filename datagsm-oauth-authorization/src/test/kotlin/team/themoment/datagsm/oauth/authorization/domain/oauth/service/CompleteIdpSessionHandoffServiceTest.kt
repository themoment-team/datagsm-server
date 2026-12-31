package team.themoment.datagsm.oauth.authorization.domain.oauth.service

import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import team.themoment.datagsm.common.domain.client.entity.ClientJpaEntity
import team.themoment.datagsm.common.domain.client.repository.ClientJpaRepository
import team.themoment.datagsm.common.domain.mfa.entity.TrustedDeviceRedisEntity
import team.themoment.datagsm.common.domain.mfa.repository.TrustedDeviceRedisRepository
import team.themoment.datagsm.common.domain.oauth.entity.IdpSessionHandoffRedisEntity
import team.themoment.datagsm.common.domain.oauth.entity.IdpSessionRedisEntity
import team.themoment.datagsm.common.domain.oauth.repository.IdpSessionHandoffRedisRepository
import team.themoment.datagsm.common.domain.oauth.repository.IdpSessionRedisRepository
import team.themoment.datagsm.common.global.data.OauthEnvironment
import team.themoment.datagsm.oauth.authorization.domain.oauth.service.impl.CompleteIdpSessionHandoffServiceImpl
import java.security.MessageDigest
import java.util.Optional

class CompleteIdpSessionHandoffServiceTest :
    DescribeSpec({

        val mockIdpSessionHandoffRedisRepository = mockk<IdpSessionHandoffRedisRepository>(relaxed = true)
        val mockIdpSessionRedisRepository = mockk<IdpSessionRedisRepository>(relaxed = true)
        val mockTrustedDeviceRedisRepository = mockk<TrustedDeviceRedisRepository>()
        val mockClientJpaRepository = mockk<ClientJpaRepository>()
        val mockOauthEnvironment = mockk<OauthEnvironment>()

        val completeIdpSessionHandoffService =
            CompleteIdpSessionHandoffServiceImpl(
                mockIdpSessionHandoffRedisRepository,
                mockIdpSessionRedisRepository,
                mockTrustedDeviceRedisRepository,
                mockClientJpaRepository,
                mockOauthEnvironment,
            )

        val sessionExpiredUrl = "http://localhost:3000/oauth/error?error=session_expired"

        // 실패하면 세션 쿠키 없이 프런트 오류 화면으로 보내 "다시 로그인"을 안내하게 한다.
        fun ResponseEntity<Void>.shouldRedirectToSessionExpired() {
            statusCode shouldBe HttpStatus.FOUND
            headers.location?.toString() shouldBe sessionExpiredUrl
            headers.getFirst(HttpHeaders.SET_COOKIE) shouldBe null
        }

        afterEach {
            clearAllMocks()
        }

        describe("CompleteIdpSessionHandoffService 클래스의") {
            describe("execute 메서드는") {

                val testTicket = "test-ticket-123"
                val testVerifier = "test-verifier-456"
                val testSessionId = "session-abc"
                val testClientId = "client-123"
                val testRedirectUri = "https://example.com/callback"
                val testRedirectUrl = "$testRedirectUri?code=test-code&state=random-state"
                val cookieName = "datagsm_idp_session"
                val sessionTtl = 28800L

                val handoff =
                    IdpSessionHandoffRedisEntity(
                        ticket = testTicket,
                        verifierHash = sha256Hex(testVerifier),
                        sessionId = testSessionId,
                        clientId = testClientId,
                        redirectUrl = testRedirectUrl,
                        ttl = 60,
                    )

                val testClient =
                    ClientJpaEntity().apply {
                        id = testClientId
                        redirectUrls = setOf(testRedirectUri)
                    }

                beforeEach {
                    every { mockOauthEnvironment.idpSessionCookieName } returns cookieName
                    every { mockOauthEnvironment.idpSessionExpirationSeconds } returns sessionTtl
                    every { mockOauthEnvironment.idpSessionCookieSecure } returns true
                    every { mockOauthEnvironment.idpSessionHandoffRequireFetchMetadata } returns false
                    every { mockOauthEnvironment.frontendUrl } returns "http://localhost:3000"
                    every { mockClientJpaRepository.findById(testClientId) } returns Optional.of(testClient)
                }

                context("유효한 티켓과 verifier가 주어졌을 때") {
                    beforeEach {
                        every { mockIdpSessionHandoffRedisRepository.findById(testTicket) } returns Optional.of(handoff)
                    }

                    it("세션 쿠키를 설정하고 원래 목적지로 302 리다이렉트되어야 한다") {
                        val response = completeIdpSessionHandoffService.execute(testTicket, testVerifier, "same-site", "navigate")

                        response.statusCode shouldBe HttpStatus.FOUND
                        response.headers.location?.toString() shouldBe testRedirectUrl

                        val setCookie = response.headers.getFirst(HttpHeaders.SET_COOKIE) ?: ""
                        setCookie shouldContain "$cookieName=$testSessionId"
                        setCookie shouldContain "HttpOnly"
                        setCookie shouldContain "Secure"
                        setCookie shouldContain "SameSite=Lax"
                        setCookie.contains("Domain=") shouldBe false
                        setCookie shouldContain "Max-Age=$sessionTtl"
                    }

                    it("티켓은 일회용이므로 사용 즉시 삭제되어야 한다") {
                        completeIdpSessionHandoffService.execute(testTicket, testVerifier, "same-site", "navigate")

                        verify(exactly = 1) { mockIdpSessionHandoffRedisRepository.deleteById(testTicket) }
                    }

                    // SP가 백엔드와 다른 도메인에 있으면 정상 로그인도 cross-site로 온다.
                    it("cross-site 최상위 내비게이션도 통과해야 한다") {
                        val response = completeIdpSessionHandoffService.execute(testTicket, testVerifier, "cross-site", "navigate")

                        response.statusCode shouldBe HttpStatus.FOUND
                        response.headers.location?.toString() shouldBe testRedirectUrl
                    }
                }

                context("기기 신뢰를 선택한 로그인일 때") {
                    val deviceSlot = slot<TrustedDeviceRedisEntity>()

                    beforeEach {
                        every { mockIdpSessionHandoffRedisRepository.findById(testTicket) } returns
                            Optional.of(handoff.copy(trustDevice = true))
                        every { mockTrustedDeviceRedisRepository.save(capture(deviceSlot)) } answers { firstArg() }
                    }

                    it("신뢰 기기 쿠키를 세션 쿠키와 함께 심고 서버에는 해시만 저장해야 한다") {
                        // Given
                        every { mockIdpSessionRedisRepository.findById(testSessionId) } returns
                            Optional.of(IdpSessionRedisEntity(sessionId = testSessionId, email = "user@gsm.hs.kr", ttl = sessionTtl))

                        // When
                        val response = completeIdpSessionHandoffService.execute(testTicket, testVerifier, "same-site", "navigate")

                        // Then
                        val cookies = response.headers[HttpHeaders.SET_COOKIE].orEmpty()
                        cookies.size shouldBe 2
                        val cookie = cookies.single { it.startsWith("datagsm_trusted_device=") }
                        cookie shouldContain "Path=/v1/oauth"
                        cookie shouldContain "Max-Age=2592000"
                        cookie shouldContain "HttpOnly"
                        cookie shouldContain "Secure"
                        cookie shouldContain "SameSite=Lax"
                        deviceSlot.captured.tokenHash shouldBe sha256Hex(cookie.substringAfter("=").substringBefore(";"))
                        deviceSlot.captured.email shouldBe "user@gsm.hs.kr"
                    }

                    it("그사이 세션이 끊겼으면 기기를 신뢰하지 않아야 한다") {
                        // Given
                        every { mockIdpSessionRedisRepository.findById(testSessionId) } returns Optional.empty()

                        // When
                        val response = completeIdpSessionHandoffService.execute(testTicket, testVerifier, "same-site", "navigate")

                        // Then
                        response.headers[HttpHeaders.SET_COOKIE].orEmpty().size shouldBe 1
                        verify(exactly = 0) { mockTrustedDeviceRedisRepository.save(any()) }
                    }
                }

                context("티켓은 맞지만 verifier가 틀렸을 때") {
                    beforeEach {
                        every { mockIdpSessionHandoffRedisRepository.findById(testTicket) } returns Optional.of(handoff)
                    }

                    it("세션을 발급하지 않고 session_expired 오류 화면으로 이동해야 한다") {
                        val response = completeIdpSessionHandoffService.execute(testTicket, "wrong-verifier", "same-site", "navigate")

                        response.shouldRedirectToSessionExpired()
                    }

                    it("티켓을 삭제하지 않아 정상 사용자의 로그인이 무효화되지 않아야 한다") {
                        completeIdpSessionHandoffService.execute(testTicket, "wrong-verifier", "same-site", "navigate")

                        // ticket만 아는 공격자가 요청 한 번으로 피해자 로그인을 깨뜨리는 것을 막는다.
                        verify(exactly = 0) { mockIdpSessionHandoffRedisRepository.deleteById(any()) }
                    }
                }

                context("최상위 내비게이션이 아닌 요청일 때") {
                    beforeEach {
                        every { mockIdpSessionHandoffRedisRepository.findById(testTicket) } returns Optional.of(handoff)
                    }

                    it("navigate가 아닌 mode는 거부되어야 한다") {
                        val response = completeIdpSessionHandoffService.execute(testTicket, testVerifier, "same-site", "no-cors")

                        response.shouldRedirectToSessionExpired()
                    }

                    it("URL을 나중에 입수해 이미지로 불러오는 시도는 거부되어야 한다") {
                        val response = completeIdpSessionHandoffService.execute(testTicket, testVerifier, "cross-site", "no-cors")

                        response.shouldRedirectToSessionExpired()
                    }

                    it("주소창 직접 입력(none)은 정상 흐름이므로 허용되어야 한다") {
                        val response = completeIdpSessionHandoffService.execute(testTicket, testVerifier, "none", "navigate")

                        response.statusCode shouldBe HttpStatus.FOUND
                        response.headers.location?.toString() shouldBe testRedirectUrl
                    }
                }

                context("Sec-Fetch 헤더를 보내지 않는 브라우저일 때") {
                    beforeEach {
                        every { mockIdpSessionHandoffRedisRepository.findById(testTicket) } returns Optional.of(handoff)
                    }

                    it("기본 설정에서는 정상 로그인을 막지 않아야 한다") {
                        val response = completeIdpSessionHandoffService.execute(testTicket, testVerifier, null, null)

                        response.statusCode shouldBe HttpStatus.FOUND
                        response.headers.location?.toString() shouldBe testRedirectUrl
                    }

                    it("엄격 모드에서는 거부되어야 한다") {
                        every { mockOauthEnvironment.idpSessionHandoffRequireFetchMetadata } returns true

                        val response = completeIdpSessionHandoffService.execute(testTicket, testVerifier, null, null)

                        response.shouldRedirectToSessionExpired()
                    }
                }

                context("저장된 redirectUrl이 더 이상 허용되지 않을 때") {
                    beforeEach {
                        every { mockIdpSessionHandoffRedisRepository.findById(testTicket) } returns Optional.of(handoff)
                        every { mockClientJpaRepository.findById(testClientId) } returns
                            Optional.of(
                                ClientJpaEntity().apply {
                                    id = testClientId
                                    redirectUrls = setOf("https://another.example.com/callback")
                                },
                            )
                    }

                    it("오픈 리다이렉트를 막기 위해 저장된 주소가 아닌 오류 화면으로 이동해야 한다") {
                        val response = completeIdpSessionHandoffService.execute(testTicket, testVerifier, "same-site", "navigate")

                        response.shouldRedirectToSessionExpired()
                    }

                    it("쓰이지 못할 티켓과 세션이 함께 정리되어야 한다") {
                        completeIdpSessionHandoffService.execute(testTicket, testVerifier, "same-site", "navigate")

                        // 검증 실패 시 세션이 남으면 8시간 동안 쓰이지 못한 채 Redis를 차지한다.
                        verify(exactly = 1) { mockIdpSessionHandoffRedisRepository.deleteById(testTicket) }
                        verify(exactly = 1) { mockIdpSessionRedisRepository.deleteById(testSessionId) }
                    }
                }

                context("로그인 도중 클라이언트가 삭제되었을 때") {
                    beforeEach {
                        every { mockIdpSessionHandoffRedisRepository.findById(testTicket) } returns Optional.of(handoff)
                        every { mockClientJpaRepository.findById(testClientId) } returns Optional.empty()
                    }

                    it("오류 화면으로 이동하고 티켓과 세션이 함께 정리되어야 한다") {
                        val response = completeIdpSessionHandoffService.execute(testTicket, testVerifier, "same-site", "navigate")

                        response.shouldRedirectToSessionExpired()
                        verify(exactly = 1) { mockIdpSessionHandoffRedisRepository.deleteById(testTicket) }
                        verify(exactly = 1) { mockIdpSessionRedisRepository.deleteById(testSessionId) }
                    }
                }

                context("등록된 URI의 접두사만 일치하는 위조 도메인일 때") {
                    val spoofedRedirectUrl = "https://example.com.attacker.io/callback?code=test-code"
                    val spoofedHandoff =
                        IdpSessionHandoffRedisEntity(
                            ticket = testTicket,
                            verifierHash = sha256Hex(testVerifier),
                            sessionId = testSessionId,
                            clientId = testClientId,
                            redirectUrl = spoofedRedirectUrl,
                            ttl = 60,
                        )

                    beforeEach {
                        every { mockIdpSessionHandoffRedisRepository.findById(testTicket) } returns
                            Optional.of(spoofedHandoff)
                        every { mockClientJpaRepository.findById(testClientId) } returns
                            Optional.of(
                                ClientJpaEntity().apply {
                                    id = testClientId
                                    redirectUrls = setOf("https://example.com")
                                },
                            )
                    }

                    it("접두사 일치만으로는 통과시키지 않아야 한다") {
                        val response = completeIdpSessionHandoffService.execute(testTicket, testVerifier, "same-site", "navigate")

                        response.shouldRedirectToSessionExpired()
                    }
                }

                context("verifier 파라미터가 아예 빠졌을 때") {
                    beforeEach {
                        every { mockIdpSessionHandoffRedisRepository.findById(testTicket) } returns Optional.of(handoff)
                    }

                    it("스프링 기본 400이 아닌 session_expired 오류 화면으로 처리되어야 한다") {
                        val response = completeIdpSessionHandoffService.execute(testTicket, null, "same-site", "navigate")

                        response.shouldRedirectToSessionExpired()
                    }
                }

                context("ticket 파라미터가 아예 빠졌을 때") {
                    it("스프링 기본 400이 아닌 session_expired 오류 화면으로 처리되어야 한다") {
                        val response = completeIdpSessionHandoffService.execute(null, testVerifier, "same-site", "navigate")

                        response.shouldRedirectToSessionExpired()
                        verify(exactly = 0) { mockIdpSessionHandoffRedisRepository.findById(any()) }
                    }
                }

                context("유효하지 않거나 만료된 티켓이 주어졌을 때") {
                    beforeEach {
                        every { mockIdpSessionHandoffRedisRepository.findById(any()) } returns Optional.empty()
                    }

                    it("session_expired 오류 화면으로 이동하고 티켓이 삭제되지 않아야 한다") {
                        val response = completeIdpSessionHandoffService.execute("expired-ticket", testVerifier, "same-site", "navigate")

                        response.shouldRedirectToSessionExpired()

                        verify(exactly = 0) { mockIdpSessionHandoffRedisRepository.deleteById(any()) }
                    }
                }
            }
        }
    })

private fun sha256Hex(value: String): String =
    MessageDigest
        .getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
