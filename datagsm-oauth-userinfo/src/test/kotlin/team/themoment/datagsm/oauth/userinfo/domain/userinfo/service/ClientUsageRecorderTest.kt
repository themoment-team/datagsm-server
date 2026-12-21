package team.themoment.datagsm.oauth.userinfo.domain.userinfo.service

import io.kotest.core.spec.style.DescribeSpec
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.springframework.dao.DataAccessResourceFailureException
import team.themoment.datagsm.common.domain.client.repository.ClientUsageRedisRepository
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class ClientUsageRecorderTest :
    DescribeSpec({
        val completedAt = Instant.parse("2026-12-22T01:23:37Z")
        val failedMinute = Instant.parse("2026-12-22T01:23:00Z")
        val clock = Clock.fixed(completedAt, ZoneOffset.UTC)

        describe("ClientUsageRecorder 클래스의") {
            describe("recordCoverage 메서드는") {
                context("사용량 기록에 실패한 요청이 있으면") {
                    it("요청 완료 시각이 속한 분을 실패로 기록한다") {
                        // Given
                        val repository = mockk<ClientUsageRedisRepository>(relaxed = true)
                        val recorder = ClientUsageRecorder(repository, clock)
                        every { repository.record("client-a", completedAt, false, null) } throws
                            DataAccessResourceFailureException("Redis unavailable")

                        // When
                        recorder.record("client-a", 200, null)
                        recorder.recordCoverage()

                        // Then
                        verifyOrder {
                            repository.record("client-a", completedAt, false, null)
                            repository.recordCoverage(failedMinute, failed = true)
                            repository.recordCoverage(completedAt)
                        }
                    }

                    it("실패 표시를 저장하지 못하면 다음 실행에서 재시도하고 성공 후에는 다시 기록하지 않는다") {
                        // Given
                        val repository = mockk<ClientUsageRedisRepository>(relaxed = true)
                        val recorder = ClientUsageRecorder(repository, clock)
                        every { repository.record("client-a", completedAt, false, null) } throws
                            DataAccessResourceFailureException("Redis unavailable")
                        every { repository.recordCoverage(failedMinute, failed = true) } throws
                            DataAccessResourceFailureException("Redis unavailable")
                        recorder.record("client-a", 200, null)

                        // When
                        recorder.recordCoverage()
                        every { repository.recordCoverage(failedMinute, failed = true) } returns Unit
                        recorder.recordCoverage()
                        recorder.recordCoverage()

                        // Then
                        verify(exactly = 2) { repository.recordCoverage(failedMinute, failed = true) }
                    }
                }
            }
        }
    })
