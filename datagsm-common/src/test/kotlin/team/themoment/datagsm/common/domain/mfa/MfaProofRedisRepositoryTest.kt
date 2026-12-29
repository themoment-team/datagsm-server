package team.themoment.datagsm.common.domain.mfa

import io.kotest.core.annotation.EnabledIf
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory
import org.testcontainers.containers.GenericContainer
import org.testcontainers.utility.DockerImageName
import team.themoment.datagsm.common.domain.mfa.repository.MfaProofRedisRepository
import team.themoment.datagsm.common.global.config.RedisConfig
import team.themoment.datagsm.common.global.support.DockerAvailableCondition

@EnabledIf(DockerAvailableCondition::class)
class MfaProofRedisRepositoryTest :
    DescribeSpec({
        val redis = GenericContainer<Nothing>(DockerImageName.parse("redis:7-alpine")).apply { withExposedPorts(6379) }
        lateinit var connectionFactory: LettuceConnectionFactory

        beforeSpec {
            redis.start()
            connectionFactory =
                LettuceConnectionFactory(redis.host, redis.getMappedPort(6379)).apply {
                    afterPropertiesSet()
                    start()
                }
        }

        afterSpec {
            connectionFactory.destroy()
            redis.stop()
        }

        describe("MfaProofRedisRepository 클래스의") {
            describe("deleteAllByEmail 메서드는") {
                it("해당 계정의 증표만 모두 지워야 한다") {
                    // Given
                    val redisTemplate = RedisConfig().redisTemplate(connectionFactory)
                    val repository = MfaProofRedisRepository(redisTemplate)
                    repository.save("token-1", "target@gsm.hs.kr")
                    repository.save("token-2", "target@gsm.hs.kr")
                    repository.save("token-3", "other@gsm.hs.kr")
                    redisTemplate.opsForValue().set("other_key", "target@gsm.hs.kr")

                    // When
                    repository.deleteAllByEmail("target@gsm.hs.kr")

                    // Then
                    listOf("token-1", "token-2", "token-3").map { repository.exists(it) } shouldBe listOf(false, false, true)
                    redisTemplate.hasKey("other_key") shouldBe true
                }
            }
        }
    })
