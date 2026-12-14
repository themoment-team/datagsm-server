package team.themoment.datagsm.common.domain.client.repository

import io.kotest.core.annotation.EnabledIf
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory
import org.testcontainers.containers.GenericContainer
import org.testcontainers.utility.DockerImageName
import team.themoment.datagsm.common.domain.oauth.repository.DockerAvailableCondition
import team.themoment.datagsm.common.global.config.RedisConfig
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.stream.IntStream

@EnabledIf(DockerAvailableCondition::class)
class ClientUsageRedisRepositoryTest :
    DescribeSpec({
        val redis = GenericContainer<Nothing>(DockerImageName.parse("redis:7-alpine")).apply { withExposedPorts(6379) }
        lateinit var connectionFactory: LettuceConnectionFactory
        lateinit var repository: ClientUsageRedisRepository

        beforeSpec {
            redis.start()
            connectionFactory =
                LettuceConnectionFactory(redis.host, redis.getMappedPort(6379)).apply {
                    afterPropertiesSet()
                    start()
                }
            repository = ClientUsageRedisRepository(RedisConfig().redisTemplate(connectionFactory))
        }

        afterSpec {
            connectionFactory.destroy()
            redis.stop()
        }

        describe("ClientUsageRedisRepository 클래스의") {
            describe("read 메서드는") {
                context("조회 경계가 정각이 아닐 때") {
                    it("경계에 해당하는 분만 합산하고 클라이언트별 집계를 분리한다") {
                        // Given
                        val start = Instant.now().truncatedTo(ChronoUnit.HOURS).minusSeconds(11_400)
                        repository.record("client-a", start.minusSeconds(1), true, 9500)
                        repository.record("client-a", start, false, 1000)
                        repository.record("client-a", start.plusSeconds(3600), true, 7200)
                        repository.record("client-a", start.plusSeconds(7200), true, 9900)
                        repository.record("client-b", start, true, 10000)

                        // When
                        val buckets = repository.read("client-a", start, Duration.ofHours(1), 2)

                        // Then
                        buckets shouldBe
                            listOf(
                                ClientUsageBucket(1, 0, 1000, false),
                                ClientUsageBucket(1, 1, 7200, false),
                            )
                    }
                }

                context("동시 요청과 수집 상태가 기록됐을 때") {
                    it("카운터와 최댓값을 보존하고 수집 실패를 정상 구간으로 표시하지 않는다") {
                        // Given
                        val start = Instant.now().truncatedTo(ChronoUnit.HOURS).minus(5, ChronoUnit.HOURS)
                        (0..3).forEach { repository.recordCoverage(start.plusSeconds(it * 15L)) }
                        IntStream.range(0, 32).parallel().forEach { index ->
                            repository.record("concurrent-client", start, index % 2 == 0, index * 100)
                        }

                        // When
                        val minute = repository.read("concurrent-client", start, Duration.ofMinutes(1), 1).single()
                        val hour = repository.read("concurrent-client", start, Duration.ofHours(1), 1).single()
                        repository.recordCoverage(start, failed = true)
                        val afterFailure = repository.read("concurrent-client", start, Duration.ofMinutes(1), 1).single()

                        // Then
                        minute shouldBe ClientUsageBucket(32, 16, 3100, true)
                        hour shouldBe minute.copy(hasFullCoverage = false)
                        afterFailure shouldBe minute.copy(hasFullCoverage = false)
                    }
                }
            }
        }
    })
