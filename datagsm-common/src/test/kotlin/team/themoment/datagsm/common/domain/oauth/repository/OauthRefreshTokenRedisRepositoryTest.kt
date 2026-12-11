package team.themoment.datagsm.common.domain.oauth.repository

import io.kotest.core.annotation.Condition
import io.kotest.core.annotation.EnabledIf
import io.kotest.core.spec.Spec
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory
import org.springframework.data.redis.core.RedisKeyValueAdapter
import org.springframework.data.redis.core.RedisKeyValueTemplate
import org.springframework.data.redis.core.RedisTemplate
import org.springframework.data.redis.core.mapping.RedisMappingContext
import org.springframework.data.redis.repository.support.RedisRepositoryFactory
import org.testcontainers.DockerClientFactory
import org.testcontainers.containers.GenericContainer
import org.testcontainers.utility.DockerImageName
import team.themoment.datagsm.common.domain.oauth.entity.OauthRefreshTokenRedisEntity
import kotlin.reflect.KClass

// 로컬에서는 Docker가 없으면 건너뛰지만, CI에서는 건너뛰지 않고 실행해 Docker가 없으면 실패로 드러나게 한다.
class DockerAvailableCondition : Condition {
    override fun evaluate(kclass: KClass<out Spec>): Boolean =
        System.getenv("CI") == "true" || DockerClientFactory.instance().isDockerAvailable
}

@EnabledIf(DockerAvailableCondition::class)
class OauthRefreshTokenRedisRepositoryTest :
    DescribeSpec({

        val redis = GenericContainer<Nothing>(DockerImageName.parse("redis:7-alpine")).apply { withExposedPorts(6379) }
        lateinit var connectionFactory: LettuceConnectionFactory
        lateinit var repository: OauthRefreshTokenRedisRepository

        fun buildToken(
            clientId: String,
            familyId: String,
        ): OauthRefreshTokenRedisEntity =
            OauthRefreshTokenRedisEntity.of(
                email = "test@gsm.hs.kr",
                clientId = clientId,
                familyId = familyId,
                token = "refresh-token-$clientId-$familyId",
                scopes = setOf("app:read"),
                ttl = 60L,
            )

        beforeSpec {
            redis.start()
            connectionFactory =
                LettuceConnectionFactory(redis.host, redis.getMappedPort(6379)).apply {
                    afterPropertiesSet()
                    start()
                }
            val redisTemplate =
                RedisTemplate<ByteArray, ByteArray>().apply {
                    setConnectionFactory(connectionFactory)
                    afterPropertiesSet()
                }
            val mappingContext = RedisMappingContext()
            val keyValueTemplate = RedisKeyValueTemplate(RedisKeyValueAdapter(redisTemplate, mappingContext), mappingContext)
            repository = RedisRepositoryFactory(keyValueTemplate).getRepository(OauthRefreshTokenRedisRepository::class.java)
        }

        afterSpec {
            connectionFactory.destroy()
            redis.stop()
        }

        beforeEach {
            connectionFactory.connection.use { it.serverCommands().flushAll() }
        }

        describe("OauthRefreshTokenRedisRepository 클래스의") {
            describe("deleteById 메서드는") {

                context("idOf로 만든 id로 refresh token을 삭제할 때") {
                    it("Redis에서 토큰과 email, clientId 인덱스가 모두 제거되어야 한다") {
                        val token = buildToken("client-a", "family-1")
                        repository.save(token)
                        repository.findAllByEmailAndClientId("test@gsm.hs.kr", "client-a").map { it.id } shouldContainExactly
                            listOf(token.id)

                        repository.deleteById(OauthRefreshTokenRedisEntity.idOf("test@gsm.hs.kr", "client-a", "family-1"))

                        repository.existsById(token.id) shouldBe false
                        repository.findAllByEmailAndClientId("test@gsm.hs.kr", "client-a").shouldBeEmpty()
                        repository.findAllByEmail("test@gsm.hs.kr").shouldBeEmpty()
                    }
                }

                context("같은 사용자와 클라이언트의 다른 family가 있을 때") {
                    it("삭제 대상 family의 토큰만 제거되어야 한다") {
                        val remaining = buildToken("client-a", "family-2")
                        repository.save(buildToken("client-a", "family-1"))
                        repository.save(remaining)

                        repository.deleteById(OauthRefreshTokenRedisEntity.idOf("test@gsm.hs.kr", "client-a", "family-1"))

                        repository.findAllByEmailAndClientId("test@gsm.hs.kr", "client-a").map { it.id } shouldContainExactly
                            listOf(remaining.id)
                    }
                }
            }

            describe("findAllByEmailAndClientId 메서드는") {

                context("같은 사용자가 여러 클라이언트에 로그인했을 때") {
                    it("해당 클라이언트의 family만 모두 반환해야 한다") {
                        val firstFamily = buildToken("client-a", "family-1")
                        val secondFamily = buildToken("client-a", "family-2")
                        repository.saveAll(listOf(firstFamily, secondFamily, buildToken("client-b", "family-3")))

                        repository.findAllByEmailAndClientId("test@gsm.hs.kr", "client-a").map { it.id } shouldContainExactlyInAnyOrder
                            listOf(firstFamily.id, secondFamily.id)
                    }
                }
            }
        }
    })
