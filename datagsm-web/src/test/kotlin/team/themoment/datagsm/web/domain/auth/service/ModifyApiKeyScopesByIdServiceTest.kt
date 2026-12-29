package team.themoment.datagsm.web.domain.auth.service

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import org.springframework.http.HttpStatus
import team.themoment.datagsm.common.domain.account.entity.AccountJpaEntity
import team.themoment.datagsm.common.domain.account.entity.constant.AccountRole
import team.themoment.datagsm.common.domain.auth.dto.request.ModifyApiKeyScopesReqDto
import team.themoment.datagsm.common.domain.auth.entity.ApiKey
import team.themoment.datagsm.common.domain.auth.repository.ApiKeyJpaRepository
import team.themoment.datagsm.web.domain.auth.service.impl.ModifyApiKeyScopesByIdServiceImpl
import team.themoment.datagsm.web.global.security.provider.CurrentUserProvider
import team.themoment.sdk.exception.ExpectedException
import java.time.LocalDateTime
import java.util.Optional
import java.util.UUID

class ModifyApiKeyScopesByIdServiceTest :
    DescribeSpec({

        val mockApiKeyRepository = mockk<ApiKeyJpaRepository>()
        val mockCurrentUserProvider = mockk<CurrentUserProvider>()
        val modifyApiKeyScopesByIdService =
            ModifyApiKeyScopesByIdServiceImpl(mockApiKeyRepository, mockCurrentUserProvider)

        fun apiKeyOwnedBy(ownerRole: AccountRole): ApiKey =
            ApiKey().apply {
                id = 1L
                value = UUID.randomUUID()
                account =
                    AccountJpaEntity().apply {
                        id = 1L
                        email = "test@gsm.hs.kr"
                        role = ownerRole
                    }
                createdAt = LocalDateTime.now().minusDays(10)
                updatedAt = LocalDateTime.now().minusDays(10)
                expiresAt = LocalDateTime.now().plusDays(5)
                scopes = setOf("student:read")
                description = "테스트용 API 키"
            }

        beforeEach {
            every { mockCurrentUserProvider.getCurrentAccount() } returns AccountJpaEntity().apply { id = 2L }
        }

        afterEach {
            clearAllMocks()
        }

        describe("ModifyApiKeyScopesByIdService 클래스의") {
            describe("execute 메서드는") {

                context("일반 사용자의 키를 읽기 범위로 수정할 때") {
                    it("키 값과 만료일은 유지하고 권한 범위만 바꾼 뒤 마스킹된 값을 반환해야 한다") {
                        // Given
                        val apiKey = apiKeyOwnedBy(AccountRole.USER)
                        val originalValue = apiKey.value
                        val originalExpiresAt = apiKey.expiresAt
                        val originalUpdatedAt = apiKey.updatedAt
                        every { mockApiKeyRepository.findById(1L) } returns Optional.of(apiKey)

                        // When
                        val result =
                            modifyApiKeyScopesByIdService.execute(1L, ModifyApiKeyScopesReqDto(setOf("club:read", "neis:read")))

                        // Then
                        apiKey.value shouldBe originalValue
                        apiKey.expiresAt shouldBe originalExpiresAt
                        apiKey.scopes shouldBe setOf("club:read", "neis:read")
                        apiKey.updatedAt.isAfter(originalUpdatedAt) shouldBe true
                        result.apiKey shouldBe apiKey.maskedValue
                        result.expiresAt shouldBe originalExpiresAt
                        result.scopes shouldBe setOf("club:read", "neis:read")
                        result.description shouldBe "테스트용 API 키"
                    }
                }

                listOf(AccountRole.ADMIN, AccountRole.ROOT).forEach { ownerRole ->
                    context("$ownerRole 계정의 키에 쓰기 범위를 지정할 때") {
                        it("권한 범위를 수정해야 한다") {
                            // Given
                            val apiKey = apiKeyOwnedBy(ownerRole)
                            every { mockApiKeyRepository.findById(1L) } returns Optional.of(apiKey)

                            // When
                            val result =
                                modifyApiKeyScopesByIdService.execute(1L, ModifyApiKeyScopesReqDto(setOf("student:write")))

                            // Then
                            result.scopes shouldBe setOf("student:write")
                        }
                    }
                }

                listOf("student:write", "unknown:read").forEach { scope ->
                    context("일반 사용자의 키에 $scope 범위를 지정할 때") {
                        it("400 예외를 던지고 권한 범위를 바꾸지 않아야 한다") {
                            // Given
                            val apiKey = apiKeyOwnedBy(AccountRole.USER)
                            every { mockApiKeyRepository.findById(1L) } returns Optional.of(apiKey)

                            // When
                            val exception =
                                shouldThrow<ExpectedException> {
                                    modifyApiKeyScopesByIdService.execute(1L, ModifyApiKeyScopesReqDto(setOf("club:read", scope)))
                                }

                            // Then
                            exception.statusCode shouldBe HttpStatus.BAD_REQUEST
                            exception.message shouldBe "API 키를 발급한 계정에 허용되지 않는 권한 범위입니다."
                            apiKey.scopes shouldBe setOf("student:read")
                        }
                    }
                }

                context("존재하지 않는 API 키 ID로 수정할 때") {
                    it("404 예외를 던져야 한다") {
                        // Given
                        every { mockApiKeyRepository.findById(999L) } returns Optional.empty()

                        // When
                        val exception =
                            shouldThrow<ExpectedException> {
                                modifyApiKeyScopesByIdService.execute(999L, ModifyApiKeyScopesReqDto(setOf("student:read")))
                            }

                        // Then
                        exception.statusCode shouldBe HttpStatus.NOT_FOUND
                        exception.message shouldBe "API 키를 찾을 수 없습니다."
                    }
                }
            }
        }
    })
