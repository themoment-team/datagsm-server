package team.themoment.datagsm.common.domain.client.repository

import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.springframework.data.redis.core.RedisCallback
import org.springframework.data.redis.core.RedisTemplate
import java.time.Duration
import java.time.Instant

class ClientUsageCoverageTest :
    DescribeSpec({
        describe("ClientUsageRedisRepository 클래스의") {
            describe("read 메서드는") {
                it("비어 있는 분이나 기존 하트비트만 있는 분은 정상으로 보고 실패 표시가 남은 분만 제외한다") {
                    // Given
                    val redis = mockk<RedisTemplate<String, String>>()
                    val empty = listOf(null, null, null, null)
                    every { redis.executePipelined(any<RedisCallback<Any?>>()) } returns
                        listOf(
                            empty,
                            listOf(null),
                            empty,
                            listOf("3"),
                            empty,
                            listOf("19"),
                            listOf("4", "0", null, "1"),
                            listOf(null),
                        )
                    val repository = ClientUsageRedisRepository(redis)
                    val start = Instant.parse("2026-12-22T01:00:00Z")

                    // When
                    val buckets = repository.read("client", start, Duration.ofMinutes(1), 4)

                    // Then
                    buckets.map { it.hasFullCoverage } shouldBe listOf(true, true, false, false)
                }
            }
        }
    })
