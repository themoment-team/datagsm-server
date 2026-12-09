package team.themoment.datagsm.web.domain.serverstatus.service

import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import team.themoment.datagsm.common.domain.serverstatus.dto.request.QueryServerIncidentReqDto
import team.themoment.datagsm.common.domain.serverstatus.entity.ServerStatusChangeJpaEntity
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerStatus
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerType
import team.themoment.datagsm.common.domain.serverstatus.repository.ServerStatusChangeJpaRepository
import team.themoment.datagsm.web.domain.serverstatus.service.impl.QueryServerIncidentServiceImpl
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

class QueryServerIncidentServiceTest :
    DescribeSpec({

        lateinit var serverStatusChangeJpaRepository: ServerStatusChangeJpaRepository
        lateinit var queryServerIncidentService: QueryServerIncidentService

        val clock = Clock.fixed(Instant.parse("2026-12-05T06:00:00Z"), ZoneId.of("Asia/Seoul"))
        val now = LocalDateTime.of(2026, 12, 5, 15, 0)

        fun change(
            serverType: ServerType,
            status: ServerStatus,
            changedAt: LocalDateTime,
        ) = ServerStatusChangeJpaEntity().apply {
            this.serverType = serverType
            currentStatus = status
            this.changedAt = changedAt
        }

        beforeEach {
            serverStatusChangeJpaRepository = mockk()
            queryServerIncidentService = QueryServerIncidentServiceImpl(serverStatusChangeJpaRepository, clock)
        }

        describe("QueryServerIncidentService 클래스의") {
            describe("execute 메서드는") {
                context("끝난 장애와 진행 중인 장애가 있을 때") {
                    beforeEach {
                        every { serverStatusChangeJpaRepository.findAllChangedSince(now.minusDays(90)) } returns
                            listOf(
                                change(ServerType.OPENAPI, ServerStatus.OPERATIONAL, now.minusHours(2)),
                                change(ServerType.OPENAPI, ServerStatus.OUTAGE, now.minusMinutes(58)),
                                change(ServerType.OPENAPI, ServerStatus.OPERATIONAL, now.minusMinutes(20)),
                                change(ServerType.WEB, ServerStatus.DEPLOYING, now.minusMinutes(30)),
                                change(ServerType.WEB, ServerStatus.OUTAGE, now.minusMinutes(10)),
                            )
                    }

                    it("장애 시작부터 정상으로 돌아올 때까지를 최근 순으로 돌려줘야 한다") {
                        // When
                        val result = queryServerIncidentService.execute(QueryServerIncidentReqDto())

                        // Then
                        result.incidents shouldHaveSize 2
                        val ongoing = result.incidents[0]
                        ongoing.serverType shouldBe ServerType.WEB
                        ongoing.endedAt shouldBe null
                        ongoing.ongoing shouldBe true
                        ongoing.durationSeconds shouldBe 600L

                        val ended = result.incidents[1]
                        ended.serverType shouldBe ServerType.OPENAPI
                        ended.serverName shouldBe "OpenAPI"
                        ended.startedAt shouldBe now.minusMinutes(58)
                        ended.endedAt shouldBe now.minusMinutes(20)
                        ended.durationSeconds shouldBe 2280L
                        ended.ongoing shouldBe false
                    }
                }

                context("장애 중에 재배포했지만 바로 복구되지 않았을 때") {
                    val changesBeforeRecovery =
                        listOf(
                            change(ServerType.OPENAPI, ServerStatus.OUTAGE, now.minusMinutes(60)),
                            change(ServerType.OPENAPI, ServerStatus.DEPLOYING, now.minusMinutes(40)),
                            change(ServerType.OPENAPI, ServerStatus.OUTAGE, now.minusMinutes(30)),
                        )

                    it("정상으로 돌아오기 전에는 진행 중인 장애 하나로 돌려줘야 한다") {
                        // Given
                        every { serverStatusChangeJpaRepository.findAllChangedSince(any()) } returns changesBeforeRecovery

                        // When
                        val result = queryServerIncidentService.execute(QueryServerIncidentReqDto())

                        // Then
                        result.incidents shouldHaveSize 1
                        result.incidents[0].startedAt shouldBe now.minusMinutes(60)
                        result.incidents[0].ongoing shouldBe true
                        result.incidents[0].durationSeconds shouldBe 3600L
                    }

                    it("정상으로 돌아온 시각을 장애 종료 시각으로 돌려줘야 한다") {
                        // Given
                        every { serverStatusChangeJpaRepository.findAllChangedSince(any()) } returns
                            changesBeforeRecovery + change(ServerType.OPENAPI, ServerStatus.OPERATIONAL, now.minusMinutes(10))

                        // When
                        val result = queryServerIncidentService.execute(QueryServerIncidentReqDto())

                        // Then
                        result.incidents shouldHaveSize 1
                        result.incidents[0].endedAt shouldBe now.minusMinutes(10)
                        result.incidents[0].durationSeconds shouldBe 3000L
                    }
                }

                context("장애 수가 limit보다 많을 때") {
                    beforeEach {
                        every { serverStatusChangeJpaRepository.findAllChangedSince(any()) } returns
                            (1..5)
                                .flatMap {
                                    listOf(
                                        change(ServerType.OPENAPI, ServerStatus.OUTAGE, now.minusHours(it * 2L)),
                                        change(ServerType.OPENAPI, ServerStatus.OPERATIONAL, now.minusHours(it * 2L).plusMinutes(5)),
                                    )
                                }.sortedBy { it.changedAt }
                    }

                    it("가장 최근 장애부터 limit개만 돌려줘야 한다") {
                        // When
                        val result = queryServerIncidentService.execute(QueryServerIncidentReqDto(limit = 2))

                        // Then
                        result.incidents shouldHaveSize 2
                        result.incidents.map { it.startedAt } shouldBe listOf(now.minusHours(2), now.minusHours(4))
                    }
                }
            }
        }
    })
