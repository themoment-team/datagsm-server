package team.themoment.datagsm.common.domain.oauth.entity

import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import org.springframework.data.redis.core.convert.MappingRedisConverter
import org.springframework.data.redis.core.convert.RedisData
import org.springframework.data.redis.core.mapping.RedisMappingContext

class OauthRefreshTokenRedisEntityTest :
    DescribeSpec({

        val converter = MappingRedisConverter(RedisMappingContext()).apply { afterPropertiesSet() }

        describe("OauthRefreshTokenRedisEntity 클래스의") {
            describe("issuedAt 필드는") {

                context("issuedAt 없이 저장된 항목을 읽을 때") {
                    it("읽기에 실패하지 않고 0이어야 한다") {
                        // Given
                        val hashWithoutIssuedAt =
                            mapOf(
                                "id" to "test@gsm.hs.kr:client-a",
                                "email" to "test@gsm.hs.kr",
                                "clientId" to "client-a",
                                "token" to "refresh-token",
                                "scopes.[0]" to "self:read",
                                "ttl" to "2592000",
                            ).entries.associate { (key, value) -> key.toByteArray() to value.toByteArray() }

                        // When
                        val token = converter.read(OauthRefreshTokenRedisEntity::class.java, RedisData(hashWithoutIssuedAt))

                        // Then
                        token.issuedAt shouldBe 0L
                        token.token shouldBe "refresh-token"
                    }
                }
            }

            describe("idOf 메서드는") {
                it("email:clientId:familyId를 반환한다") {
                    OauthRefreshTokenRedisEntity.idOf("test@gsm.hs.kr", "client-a", "family-1") shouldBe
                        "test@gsm.hs.kr:client-a:family-1"
                }
            }
        }
    })
