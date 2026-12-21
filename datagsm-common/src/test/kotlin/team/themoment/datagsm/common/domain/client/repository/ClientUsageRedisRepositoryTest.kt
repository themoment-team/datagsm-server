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

        fun record(
            clientId: String,
            instant: Instant,
            errors: Long,
            peak: Int,
        ) {
            val hour = instant.truncatedTo(ChronoUnit.HOURS)
            val minute = Duration.between(hour, instant).toMinutes().toInt()
            repository.recordBatch(
                clientId,
                hour,
                "writer",
                instant.epochSecond,
                mapOf(minute to ClientUsageDelta(1, errors, peak)),
            )
        }

        describe("ClientUsageRedisRepository 클래스의") {
            describe("read 메서드는") {
                context("조회 경계가 정각이 아닐 때") {
                    it("경계에 해당하는 분만 합산하고 클라이언트별 집계를 분리한다") {
                        // Given
                        val start = Instant.now().truncatedTo(ChronoUnit.HOURS).minusSeconds(11_400)
                        record("client-a", start.minusSeconds(1), 1, 9500)
                        record("client-a", start, 0, 1000)
                        record("client-a", start.plusSeconds(3600), 1, 7200)
                        record("client-a", start.plusSeconds(7200), 1, 9900)
                        record("client-b", start, 1, 10000)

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
                    it("카운터와 최댓값을 보존하고 수집 기록이 빠진 구간을 구분한다") {
                        // Given
                        val start = Instant.now().truncatedTo(ChronoUnit.HOURS).minus(5, ChronoUnit.HOURS)
                        (0..3).forEach { repository.recordCoverage(start.plusSeconds(it * 15L)) }
                        IntStream.range(0, 32).parallel().forEach { index ->
                            repository.recordBatch(
                                "concurrent-client",
                                start,
                                "writer-$index",
                                1,
                                mapOf(0 to ClientUsageDelta(1, if (index % 2 == 0) 1 else 0, index * 100)),
                            )
                        }

                        // When
                        val minute = repository.read("concurrent-client", start, Duration.ofMinutes(1), 1).single()
                        val hour = repository.read("concurrent-client", start, Duration.ofHours(1), 1).single()

                        // Then
                        minute shouldBe ClientUsageBucket(32, 16, 3100, true)
                        hour shouldBe minute.copy(hasFullCoverage = false)
                    }
                }
            }

            describe("recordBatch 메서드는") {
                it("같은 수집기의 묶음이 재전송되어도 분·시간 합계에 한 번만 반영한다") {
                    // Given
                    val hour = Instant.now().truncatedTo(ChronoUnit.HOURS).minus(6, ChronoUnit.HOURS)
                    val first = mapOf(0 to ClientUsageDelta(5, 2, 7200), 1 to ClientUsageDelta(3, 1, null))
                    val next = mapOf(0 to ClientUsageDelta(2, 0, 4000))

                    // When
                    repository.recordBatch("retry-client", hour, "writer-a", 1, first)
                    repository.recordBatch("retry-client", hour, "writer-a", 1, first)
                    repository.recordBatch("retry-client", hour, "writer-a", 2, next)
                    repository.recordBatch("retry-client", hour, "writer-a", 1, first)
                    repository.recordBatch("retry-client", hour, "writer-b", 1, next)

                    // Then
                    repository.read("retry-client", hour, Duration.ofHours(1), 1).single() shouldBe
                        ClientUsageBucket(12, 3, 7200, false)
                    repository.read("retry-client", hour, Duration.ofMinutes(1), 2) shouldBe
                        listOf(ClientUsageBucket(9, 2, 7200, false), ClientUsageBucket(3, 1, null, false))
                }
            }
        }
    })
