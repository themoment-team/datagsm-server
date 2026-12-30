package team.themoment.datagsm.oauth.userinfo.domain.userinfo.service

import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.springframework.dao.DataAccessResourceFailureException
import team.themoment.datagsm.common.domain.client.repository.ClientUsageDelta
import team.themoment.datagsm.common.domain.client.repository.ClientUsageRedisRepository
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class ClientUsageRecorderTest :
    DescribeSpec({
        val completedAt = Instant.parse("2026-12-22T01:23:37Z")
        val hour = Instant.parse("2026-12-22T01:00:00Z")
        val clock = Clock.fixed(completedAt, ZoneOffset.UTC)

        describe("ClientUsageRecorder 클래스의") {
            describe("flush 메서드는") {
                it("메모리에 쌓인 같은 분의 요청을 한 묶음으로 저장한다") {
                    // Given
                    val repository = mockk<ClientUsageRedisRepository>(relaxed = true)
                    val recorder = ClientUsageRecorder(repository, clock).apply { start() }
                    recorder.record("client-a", 200, 7200)
                    recorder.record("client-a", 429, 7000)
                    verify(exactly = 0) { repository.recordBatch(any(), any(), any(), any(), any()) }

                    // When
                    recorder.flush()
                    recorder.flush()

                    // Then
                    verify(exactly = 1) { repository.recordBatch("client-a", hour, any(), 1, mapOf(23 to ClientUsageDelta(2, 1, 7200))) }
                    verify(exactly = 1) { repository.recordBatch(any(), any(), any(), any(), any()) }
                }

                it("저장에 실패한 묶음을 같은 식별자로 먼저 재시도하고 이후 요청은 새 묶음으로 저장한다") {
                    // Given
                    val repository = mockk<ClientUsageRedisRepository>(relaxed = true)
                    val recorder = ClientUsageRecorder(repository, clock).apply { start() }
                    val writers = mutableListOf<String>()
                    val sequences = mutableListOf<Long>()
                    val payloads = mutableListOf<Map<Int, ClientUsageDelta>>()
                    every {
                        repository.recordBatch("client-a", hour, capture(writers), capture(sequences), capture(payloads))
                    } throws DataAccessResourceFailureException("Redis unavailable") andThen Unit

                    // When
                    recorder.record("client-a", 200, 7200)
                    recorder.flush()
                    recorder.record("client-a", 500, null)
                    recorder.flush()
                    recorder.flush()

                    // Then
                    sequences shouldBe listOf(1L, 1L, 2L)
                    writers.distinct().size shouldBe 1
                    verify(exactly = 1) { repository.recordBatchFailure("client-a", hour, writers.first(), 1, setOf(23)) }
                    payloads shouldBe
                        listOf(
                            mapOf(23 to ClientUsageDelta(1, 0, 7200)),
                            mapOf(23 to ClientUsageDelta(1, 0, 7200)),
                            mapOf(23 to ClientUsageDelta(1, 1, null)),
                        )
                }

                it("실패 표시를 저장하지 못하면 묶음 저장도 실패한 다음 주기에 같은 식별자로 다시 표시한다") {
                    // Given
                    val repository = mockk<ClientUsageRedisRepository>(relaxed = true)
                    val recorder = ClientUsageRecorder(repository, clock).apply { start() }
                    val delta = mapOf(23 to ClientUsageDelta(1, 0, null))
                    val exception = DataAccessResourceFailureException("Redis unavailable")
                    every { repository.recordBatch("client-a", hour, any(), 1, delta) } throws exception
                    every { repository.recordBatchFailure("client-a", hour, any(), 1, setOf(23)) } throws exception andThen Unit
                    recorder.record("client-a", 200, null)

                    // When
                    recorder.flush()
                    recorder.flush()

                    // Then
                    verifyOrder {
                        repository.recordBatch("client-a", hour, any(), 1, delta)
                        repository.recordBatchFailure("client-a", hour, any(), 1, setOf(23))
                        repository.recordBatch("client-a", hour, any(), 1, delta)
                        repository.recordBatchFailure("client-a", hour, any(), 1, setOf(23))
                    }
                }

                it("저장에 실패하면 대기 중인 모든 클라이언트의 누락 표시를 시도한다") {
                    // Given
                    val repository = mockk<ClientUsageRedisRepository>(relaxed = true)
                    val recorder = ClientUsageRecorder(repository, clock).apply { start() }
                    val failure = DataAccessResourceFailureException("Redis unavailable")
                    every { repository.recordBatch(any(), any(), any(), any(), any()) } throws failure
                    every { repository.recordBatchFailure(any(), any(), any(), any(), any()) } throws failure
                    recorder.record("client-a", 200, 7200)
                    recorder.record("client-b", 200, 7200)

                    // When
                    recorder.flush()

                    // Then
                    verify(exactly = 1) { repository.recordBatchFailure("client-a", hour, any(), 1, setOf(23)) }
                    verify(exactly = 1) { repository.recordBatchFailure("client-b", hour, any(), 1, setOf(23)) }
                }

                it("요청이 없으면 Redis에 수집 상태를 쓰지 않는다") {
                    // Given
                    val repository = mockk<ClientUsageRedisRepository>()
                    val recorder = ClientUsageRecorder(repository, clock).apply { start() }

                    // When
                    recorder.flush()
                    recorder.stop()

                    // Then
                    verify(exactly = 0) {
                        repository.recordBatch(any(), any(), any(), any(), any())
                        repository.recordBatchFailure(any(), any(), any(), any(), any())
                    }
                }
            }

            describe("stop 메서드는") {
                it("다음 주기를 기다리지 않고 남은 묶음을 저장한다") {
                    // Given
                    val repository = mockk<ClientUsageRedisRepository>(relaxed = true)
                    val recorder = ClientUsageRecorder(repository, clock).apply { start() }
                    recorder.record("client-a", 200, null)

                    // When
                    recorder.stop()

                    // Then
                    verify(exactly = 1) { repository.recordBatch("client-a", hour, any(), 1, mapOf(23 to ClientUsageDelta(1, 0, null))) }
                    recorder.isRunning() shouldBe false
                }
            }
        }
    })
