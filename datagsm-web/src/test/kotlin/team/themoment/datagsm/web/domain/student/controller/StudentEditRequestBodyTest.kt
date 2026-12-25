package team.themoment.datagsm.web.domain.student.controller

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import jakarta.validation.Validation
import team.themoment.datagsm.common.domain.student.dto.request.ApplyStudentEditReqDto
import team.themoment.datagsm.common.domain.student.dto.request.RejectStudentEditReqDto
import team.themoment.datagsm.common.domain.student.entity.constant.StudentEditField
import tools.jackson.core.JacksonException
import tools.jackson.databind.ObjectMapper

class StudentEditRequestBodyTest :
    DescribeSpec({
        val mapper = ObjectMapper()
        val factory = Validation.buildDefaultValidatorFactory()
        afterSpec { factory.close() }

        describe("StudentEditRequestDeserializer 클래스의") {
            describe("deserialize 메서드는") {
                context("학생이 명시적으로 동아리 해제를 요청하면") {
                    it("선택한 동아리의 null 값을 보존한다") {
                        val body = """{"fields":["MAJOR_CLUB"],"majorClubId":null}"""

                        val request = mapper.readValue(body, ApplyStudentEditReqDto::class.java)

                        request.fields shouldBe setOf(StudentEditField.MAJOR_CLUB)
                        request.majorClubId shouldBe null
                    }
                }

                context("항목과 값이 일치하지 않으면") {
                    listOf(
                        """{"fields":["MAJOR_CLUB"]}""",
                        """{"fields":["DORMITORY_ROOM_NUMBER"],"dormitoryRoomNumber":null}""",
                        """{"fields":["MAJOR_CLUB"],"majorClubId":3,"studentId":4}""",
                        """{"fields":["STUDENT_NUMBER"],"studentNumber":1102}""",
                        """{"fields":["MAJOR_CLUB"],"majorClubId":1.5}""",
                        """{"fields":[]}""",
                    ).forEach { body ->
                        it("잘못된 신청을 거부한다 $body") {
                            shouldThrow<JacksonException> { mapper.readValue(body, ApplyStudentEditReqDto::class.java) }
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
