package team.themoment.datagsm.web.global.security.mfa

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.springframework.http.HttpStatus
import org.springframework.web.method.HandlerMethod
import team.themoment.datagsm.common.domain.account.entity.constant.AccountRole
import team.themoment.datagsm.common.domain.mfa.repository.MfaProofRedisRepository
import team.themoment.datagsm.web.global.data.MfaEnvironment
import team.themoment.datagsm.web.global.security.authentication.WebUserAuthenticationToken
import team.themoment.datagsm.web.global.security.authentication.principal.WebUserPrincipal
import team.themoment.datagsm.web.global.security.provider.CurrentUserProvider
import team.themoment.sdk.exception.ExpectedException

class RequireMfaInterceptorTest :
    DescribeSpec({
        class TestController {
            @RequireMfa
            fun protected() = Unit

            fun open() = Unit
        }

        lateinit var mfaProofRedisRepository: MfaProofRedisRepository

        beforeEach { mfaProofRedisRepository = mockk() }

        fun preHandle(
            method: String,
            enabled: Boolean = true,
        ): Boolean {
            val currentUserProvider = mockk<CurrentUserProvider>()
            every { currentUserProvider.getAuthentication() } returns
                WebUserAuthenticationToken(WebUserPrincipal("user@gsm.hs.kr", "hash-1"), listOf(AccountRole.USER))
            return RequireMfaInterceptor(MfaGuard(MfaEnvironment(enabled), currentUserProvider, mfaProofRedisRepository))
                .preHandle(mockk(), mockk(), HandlerMethod(TestController(), method))
        }

        describe("RequireMfaInterceptor 클래스의") {
            describe("preHandle 메서드는") {
                it("이 access token의 증표가 있으면 통과시켜야 한다") {
                    every { mfaProofRedisRepository.exists("hash-1") } returns true
                    preHandle("protected") shouldBe true
                }

                it("이 access token의 증표가 없으면 428 예외를 던져야 한다") {
                    every { mfaProofRedisRepository.exists("hash-1") } returns false
                    shouldThrow<ExpectedException> { preHandle("protected") }.statusCode shouldBe HttpStatus.PRECONDITION_REQUIRED
                }

                it("@RequireMfa가 없거나 추가 인증이 꺼져 있으면 증표를 확인하지 않아야 한다") {
                    preHandle("open") shouldBe true
                    preHandle("protected", enabled = false) shouldBe true
                    verify(exactly = 0) { mfaProofRedisRepository.exists(any()) }
                }
            }
        }
    })
