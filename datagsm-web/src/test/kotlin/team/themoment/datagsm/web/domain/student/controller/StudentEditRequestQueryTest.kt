package team.themoment.datagsm.web.domain.student.controller

import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import team.themoment.datagsm.common.domain.student.dto.response.StudentEditRequestListResDto
import team.themoment.datagsm.common.domain.student.entity.constant.StudentEditStatus
import team.themoment.datagsm.web.domain.student.service.QueryStudentEditRequestService

class StudentEditRequestQueryTest :
    DescribeSpec({
        val service = mockk<QueryStudentEditRequestService>()
        val controller = StudentEditRequestController(mockk(), service, mockk(), mockk())
        val mvc = MockMvcBuilders.standaloneSetup(controller).build()
        val path = "/v1/students/requests"
        every { service.execute(any()) } returns StudentEditRequestListResDto(0, 0, emptyList())

        describe("StudentEditRequestController 클래스의") {
            describe("search 메서드는") {
                context("상태를 생략하거나 유효한 상태를 전달하면") {
                    listOf(
                        null to StudentEditStatus.PENDING,
                        "" to StudentEditStatus.PENDING,
                        "  " to StudentEditStatus.PENDING,
                        "ALL" to null,
                        "ACCEPTED" to StudentEditStatus.ACCEPTED,
                    ).forEach { (input, expected) ->
                        it("상태 입력이 ${input ?: "없을 때"} 조회 조건을 변환한다") {
                            val request = get(path)
                            input?.let { request.param("requestStatus", it) }

                            val result = mvc.perform(request).andReturn()

                            result.response.status shouldBe 200
                            verify { service.execute(match { it.requestStatus == expected }) }
                        }
                    }
                }

                context("지원하지 않는 상태를 전달하면") {
                    it("400을 반환한다") {
                        val request = get(path).param("requestStatus", "INVALID")

                        val result = mvc.perform(request).andReturn()

                        result.response.status shouldBe 400
                    }
                }
            }
        }
    })
