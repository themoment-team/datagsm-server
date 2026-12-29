package team.themoment.datagsm.oauth.authorization.domain.account.password.service.impl

import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.springframework.security.crypto.password.PasswordEncoder
import team.themoment.datagsm.common.domain.account.dto.request.ChangePasswordReqDto
import team.themoment.datagsm.common.domain.account.dto.request.SendPasswordResetEmailReqDto
import team.themoment.datagsm.common.domain.account.dto.request.VerifyPasswordResetCodeReqDto
import team.themoment.datagsm.common.domain.account.entity.AccountJpaEntity
import team.themoment.datagsm.common.domain.account.entity.PasswordResetCodeRedisEntity
import team.themoment.datagsm.common.domain.account.repository.AccountJpaRepository
import team.themoment.datagsm.common.domain.account.repository.PasswordResetCodeRedisRepository
import team.themoment.datagsm.oauth.authorization.domain.account.service.impl.CheckPasswordResetCodeServiceImpl
import team.themoment.datagsm.oauth.authorization.domain.account.service.impl.ModifyPasswordServiceImpl
import team.themoment.datagsm.oauth.authorization.domain.account.service.impl.SendPasswordResetEmailServiceImpl
import team.themoment.datagsm.oauth.authorization.global.data.MfaEnvironment
import team.themoment.datagsm.oauth.authorization.global.service.EmailSenderService
import java.util.Optional

class PasswordResetEmailCaseTest :
    DescribeSpec({
        describe("비밀번호 재설정 흐름은") {
            context("단계마다 이메일 대소문자를 계정과 다르게 입력하면") {
                it("같은 재설정 코드로 비밀번호를 변경한다") {
                    // Given
                    val codes = mutableMapOf<String, PasswordResetCodeRedisEntity>()
                    val codeRepository =
                        mockk<PasswordResetCodeRedisRepository> {
                            every { save(any()) } answers {
                                firstArg<PasswordResetCodeRedisEntity>().also { codes[it.email] = it }
                            }
                            every { findById(any()) } answers { Optional.ofNullable(codes[firstArg()]) }
                            every { deleteById(any()) } answers { codes.remove(firstArg<String>()) }
                        }
                    val account =
                        AccountJpaEntity().apply {
                            email = "User@gsm.hs.kr"
                            password = "old"
                        }
                    val accountRepository =
                        mockk<AccountJpaRepository> {
                            every { findByEmail(match { it.equals(account.email, ignoreCase = true) }) } returns Optional.of(account)
                            every { save(any()) } answers { firstArg() }
                        }
                    val passwordEncoder =
                        mockk<PasswordEncoder> {
                            every { matches(any(), any()) } returns false
                            every { encode(any()) } returns "new"
                        }
                    val emailSender = mockk<EmailSenderService>(relaxed = true)

                    // When
                    SendPasswordResetEmailServiceImpl(codeRepository, accountRepository, emailSender)
                        .execute(SendPasswordResetEmailReqDto("USER@gsm.hs.kr"))
                    val code = codes.values.single().code
                    CheckPasswordResetCodeServiceImpl(codeRepository)
                        .execute(VerifyPasswordResetCodeReqDto("user@gsm.hs.kr", code))
                    ModifyPasswordServiceImpl(
                        codeRepository,
                        accountRepository,
                        passwordEncoder,
                        mockk(relaxed = true),
                        mockk(relaxed = true),
                        mockk(relaxed = true),
                        mockk(relaxed = true),
                        mockk(),
                        mockk(),
                        mockk(),
                        MfaEnvironment(false, "datagsm.kr", emptySet(), emptySet()),
                    ).execute(ChangePasswordReqDto("uSER@gsm.hs.kr", code, "new-password"))

                    // Then
                    account.password shouldBe "new"
                    codes.keys.shouldBeEmpty()
                    verify { emailSender.sendEmail(account.email, any(), code) }
                }
            }
        }
    })
