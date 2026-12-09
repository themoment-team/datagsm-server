package team.themoment.datagsm.common.domain.serverstatus.listener

import io.kotest.assertions.throwables.shouldNotThrowAny
import io.kotest.core.spec.style.DescribeSpec
import io.mockk.every
import io.mockk.justRun
import io.mockk.mockk
import io.mockk.verify
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.ApplicationContext
import org.springframework.context.event.ContextClosedEvent
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerLifecycleEventType
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerType
import team.themoment.datagsm.common.domain.serverstatus.service.ServerStatusRecorder
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

class ServerLifecycleListenerTest :
    DescribeSpec({

        lateinit var serverStatusRecorder: ServerStatusRecorder
        val clock = Clock.fixed(Instant.parse("2026-12-05T05:00:00Z"), ZoneId.of("Asia/Seoul"))
        val now = LocalDateTime.of(2026, 12, 5, 14, 0)

        beforeEach {
            serverStatusRecorder = mockk()
            justRun { serverStatusRecorder.recordLifecycleEvent(any(), any(), any()) }
        }

        describe("ServerLifecycleListener 클래스의") {
            describe("handleApplicationReady 메서드는") {
                context("등록된 서버 이름으로 실행될 때") {
                    it("해당 서버의 시작 기록을 남겨야 한다") {
                        // Given
                        val listener = ServerLifecycleListener(serverStatusRecorder, "datagsm-openapi", clock)

                        // When
                        listener.handleApplicationReady(mockk<ApplicationReadyEvent>())

                        // Then
                        verify(exactly = 1) {
                            serverStatusRecorder.recordLifecycleEvent(ServerType.OPENAPI, ServerLifecycleEventType.STARTED, now)
                        }
                    }
                }

                context("등록되지 않은 서버 이름으로 실행될 때") {
                    it("기록하지 않아야 한다") {
                        // Given
                        val listener = ServerLifecycleListener(serverStatusRecorder, "unknown-app", clock)

                        // When
                        listener.handleApplicationReady(mockk<ApplicationReadyEvent>())

                        // Then
                        verify(exactly = 0) { serverStatusRecorder.recordLifecycleEvent(any(), any(), any()) }
                    }
                }

                context("기록 중 예외가 발생할 때") {
                    beforeEach {
                        every { serverStatusRecorder.recordLifecycleEvent(any(), any(), any()) } throws RuntimeException("DB down")
                    }

                    it("예외를 밖으로 던지지 않아야 한다") {
                        // Given
                        val listener = ServerLifecycleListener(serverStatusRecorder, "datagsm-web", clock)

                        // When & Then
                        shouldNotThrowAny { listener.handleApplicationReady(mockk<ApplicationReadyEvent>()) }
                    }
                }
            }

            describe("handleContextClosed 메서드는") {
                context("루트 컨텍스트가 닫힐 때") {
                    it("종료 기록을 남겨야 한다") {
                        // Given
                        val listener = ServerLifecycleListener(serverStatusRecorder, "datagsm-web", clock)
                        val context = mockk<ApplicationContext> { every { parent } returns null }

                        // When
                        listener.handleContextClosed(ContextClosedEvent(context))

                        // Then
                        verify(exactly = 1) {
                            serverStatusRecorder.recordLifecycleEvent(ServerType.WEB, ServerLifecycleEventType.STOPPED, now)
                        }
                    }
                }

                context("자식 컨텍스트가 닫힐 때") {
                    it("기록하지 않아야 한다") {
                        // Given
                        val listener = ServerLifecycleListener(serverStatusRecorder, "datagsm-web", clock)
                        val context = mockk<ApplicationContext> { every { parent } returns mockk() }

                        // When
                        listener.handleContextClosed(ContextClosedEvent(context))

                        // Then
                        verify(exactly = 0) { serverStatusRecorder.recordLifecycleEvent(any(), any(), any()) }
                    }
                }
            }
        }
    })
