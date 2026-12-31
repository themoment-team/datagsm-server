package team.themoment.datagsm.web.domain.student.controller

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import jakarta.validation.Validation
import org.springframework.http.HttpStatus
import team.themoment.datagsm.common.domain.student.dto.request.ApplyStudentEditReqDto
import team.themoment.datagsm.common.domain.student.dto.request.RejectStudentEditReqDto
import team.themoment.datagsm.common.domain.student.entity.constant.StudentEditField
import team.themoment.datagsm.common.global.common.error.GlobalExceptionHandler
import team.themoment.datagsm.web.domain.student.service.impl.ApplyStudentEditRequestServiceImpl
import team.themoment.sdk.exception.ExpectedException
import tools.jackson.databind.ObjectMapper

class StudentEditRequestBodyTest :
    DescribeSpec({
        val mapper = ObjectMapper()
        val factory = Validation.buildDefaultValidatorFactory()
        afterSpec { factory.close() }

        val service = ApplyStudentEditRequestServiceImpl(mockk(), mockk(), mockk(), factory.validator)
        val controller = StudentEditRequestController(service, mockk(), mockk(), mockk())
        val handler = GlobalExceptionHandler(environment = mockk(), errorMessageResolver = mockk(), templateEngine = mockk())

        describe("StudentEditRequestController 클래스의") {
            describe("apply 메서드는") {
                context("신청 본문에 잘못된 항목이나 값이 있으면") {
                    listOf(
                        """{"fields":["MAJOR_CLUB"]}""" to "선택한 항목과 입력한 값이 일치하지 않습니다.",
                        """{"fields":["DORMITORY_ROOM_NUMBER"],"dormitoryRoomNumber":null}""" to "기숙사 호실은 정수로 입력해야 합니다.",
                        """{"fields":["MAJOR_CLUB"],"majorClubId":3,"studentId":4}""" to "선택한 항목과 입력한 값이 일치하지 않습니다.",
                        """{"fields":["STUDENT_NUMBER"],"studentNumber":1102}""" to "지원하지 않는 변경 항목입니다.",
                        """{"fields":["MAJOR_CLUB"],"majorClubId":1.5}""" to "동아리 ID는 양의 정수로 입력해야 합니다.",
                        """{"fields":[]}""" to "변경할 항목을 선택해야 합니다.",
                        """{"fields":[{}]}""" to "지원하지 않는 변경 항목입니다.",
                        """{"fields":[[]]}""" to "지원하지 않는 변경 항목입니다.",
                        """{"fields":["DORMITORY_ROOM_NUMBER"],"dormitoryRoomNumber":519}""" to "기숙사 호실은 201부터 518까지 입력해야 합니다.",
                    ).forEach { (body, message) ->
                        it("400 응답에 검증 사유를 담는다 $body") {
                            val request = mapper.readTree(body)

                            val error = shouldThrow<ExpectedException> { controller.apply(request) }
                            val response = handler.expectedException(error)

                            response.statusCode shouldBe HttpStatus.BAD_REQUEST
                            response.body?.message shouldBe message
                        }
                    }
                }

                context("입력 범위를 벗어나면") {
                    it("호실과 거절 사유의 검증에 실패한다") {
                        val validator = factory.validator
                        val room = ApplyStudentEditReqDto(setOf(StudentEditField.DORMITORY_ROOM_NUMBER), 519)

                        validator.validate(room).size shouldBe 1
                        validator.validate(RejectStudentEditReqDto("   ")).size shouldBe 1
                        validator.validate(RejectStudentEditReqDto("가".repeat(501))).size shouldBe 1
                    }
                }
            }
        }
    })
