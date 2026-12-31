package team.themoment.datagsm.web.domain.student.service

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.justRun
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.apache.poi.xssf.usermodel.XSSFWorkbook
import org.springframework.context.ApplicationEventPublisher
import org.springframework.http.HttpStatus
import org.springframework.mock.web.MockMultipartFile
import team.themoment.datagsm.common.domain.club.entity.ClubJpaEntity
import team.themoment.datagsm.common.domain.club.entity.constant.ClubType
import team.themoment.datagsm.common.domain.club.repository.ClubJpaRepository
import team.themoment.datagsm.common.domain.event.dto.internal.EventDispatchRequested
import team.themoment.datagsm.common.domain.event.dto.payload.EventChangedData
import team.themoment.datagsm.common.domain.event.dto.payload.StudentEventObject
import team.themoment.datagsm.common.domain.event.entity.constant.EventType
import team.themoment.datagsm.common.domain.student.dto.internal.StudentBulkUpdateDto
import team.themoment.datagsm.common.domain.student.entity.StudentJpaEntity
import team.themoment.datagsm.common.domain.student.entity.StudentNumber
import team.themoment.datagsm.common.domain.student.entity.constant.Major
import team.themoment.datagsm.common.domain.student.entity.constant.Sex
import team.themoment.datagsm.common.domain.student.entity.constant.StudentRole
import team.themoment.datagsm.common.domain.student.repository.StudentJpaRepository
import team.themoment.datagsm.web.domain.student.service.impl.ModifyStudentExcelServiceImpl
import team.themoment.sdk.exception.ExpectedException
import java.io.ByteArrayOutputStream

private const val NAME_COL_IDX = 0
private const val STUDENT_NUMBER_COL_IDX = 1
private const val EMAIL_COL_IDX = 2
private const val MAJOR_COL_IDX = 3
private const val MAJOR_CLUB_COL_IDX = 4
private const val AUTONOMOUS_COL_IDX = 5
private const val DORMITORY_ROOM_NUMBER_COL_IDX = 6
private const val STUDENT_ROLE_COL_IDX = 7
private const val SEX_COL_IDX = 8

class ModifyStudentExcelServiceTest :
    DescribeSpec({

        lateinit var mockStudentRepository: StudentJpaRepository
        lateinit var mockClubRepository: ClubJpaRepository
        lateinit var mockApplicationEventPublisher: ApplicationEventPublisher
        lateinit var modifyStudentExcelService: ModifyStudentExcelService

        beforeEach {
            mockStudentRepository = mockk<StudentJpaRepository>()
            mockClubRepository = mockk<ClubJpaRepository>()
            mockApplicationEventPublisher = mockk<ApplicationEventPublisher>()
            justRun { mockApplicationEventPublisher.publishEvent(any<EventDispatchRequested>()) }
            modifyStudentExcelService =
                ModifyStudentExcelServiceImpl(mockStudentRepository, mockClubRepository, mockApplicationEventPublisher)
        }

        fun createValidExcelFile(
            role: String = "일반학생",
            major: String = "SW개발과",
            name: String = "홍길동",
            email: String = "hong@gsm.hs.kr",
        ): ByteArray {
            val workbook = XSSFWorkbook()

            val sheet1 = workbook.createSheet("1학년")
            val header1 = sheet1.createRow(0)
            header1.createCell(NAME_COL_IDX).setCellValue("학생명")
            header1.createCell(STUDENT_NUMBER_COL_IDX).setCellValue("학번")
            header1.createCell(EMAIL_COL_IDX).setCellValue("이메일")
            header1.createCell(MAJOR_COL_IDX).setCellValue("학과")
            header1.createCell(MAJOR_CLUB_COL_IDX).setCellValue("전공동아리")
            header1.createCell(AUTONOMOUS_COL_IDX).setCellValue("창체동아리")
            header1.createCell(DORMITORY_ROOM_NUMBER_COL_IDX).setCellValue("호실")
            header1.createCell(STUDENT_ROLE_COL_IDX).setCellValue("소속")
            header1.createCell(SEX_COL_IDX).setCellValue("성별")

            val data1 = sheet1.createRow(1)
            data1.createCell(NAME_COL_IDX).setCellValue(name)
            data1.createCell(STUDENT_NUMBER_COL_IDX).setCellValue("1101")
            data1.createCell(EMAIL_COL_IDX).setCellValue(email)
            data1.createCell(MAJOR_COL_IDX).setCellValue(major)
            data1.createCell(MAJOR_CLUB_COL_IDX).setCellValue("SW개발동아리")
            data1.createCell(AUTONOMOUS_COL_IDX).setCellValue("창체동아리B")
            data1.createCell(DORMITORY_ROOM_NUMBER_COL_IDX).setCellValue("301")
            data1.createCell(STUDENT_ROLE_COL_IDX).setCellValue(role)
            data1.createCell(SEX_COL_IDX).setCellValue("남자")

            val sheet2 = workbook.createSheet("2학년")
            val header2 = sheet2.createRow(0)
            for (i in 0..8) {
                header2.createCell(i).setCellValue(header1.getCell(i).stringCellValue)
            }

            val sheet3 = workbook.createSheet("3학년")
            val header3 = sheet3.createRow(0)
            for (i in 0..8) {
                header3.createCell(i).setCellValue(header1.getCell(i).stringCellValue)
            }

            val output = ByteArrayOutputStream()
            workbook.write(output)
            workbook.close()
            return output.toByteArray()
        }

        describe("ModifyStudentExcelService 클래스의") {
            describe("execute 메서드는") {

                context("정상적인 Excel 파일로 학생 정보를 수정할 때") {
                    val excelBytes = createValidExcelFile()
                    val file =
                        MockMultipartFile(
                            "file",
                            "students.xlsx",
                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                            excelBytes,
                        )

                    val existingStudent =
                        StudentJpaEntity().apply {
                            id = 1L
                            name = "기존이름"
                            studentNumber = StudentNumber(1, 1, 1)
                            email = "hong@gsm.hs.kr"
                            major = Major.AI
                            role = StudentRole.GENERAL_STUDENT
                            sex = Sex.WOMAN
                        }

                    val majorClub =
                        ClubJpaEntity().apply {
                            id = 1L
                            name = "SW개발동아리"
                            type = ClubType.MAJOR_CLUB
                        }

                    val autonomousClub =
                        ClubJpaEntity().apply {
                            id = 3L
                            name = "창체동아리B"
                            type = ClubType.AUTONOMOUS_CLUB
                        }

                    beforeEach {
                        every { mockStudentRepository.findAllStudents() } returns listOf(existingStudent)
                        every { mockClubRepository.findAllByNameInAndType(listOf("SW개발동아리"), ClubType.MAJOR_CLUB) } returns
                            listOf(majorClub)
                        every { mockClubRepository.findAllByNameInAndType(listOf("창체동아리B"), ClubType.AUTONOMOUS_CLUB) } returns
                            listOf(autonomousClub)
                        every { mockStudentRepository.bulkUpdateStudentFields(any<List<StudentBulkUpdateDto>>()) } just Runs
                    }

                    it("학생 정보를 수정하고 성공 메시지를 반환해야 한다") {
                        val eventSlot = slot<EventDispatchRequested>()
                        justRun {
                            mockApplicationEventPublisher.publishEvent(capture(eventSlot))
                        }

                        val result = modifyStudentExcelService.execute(file)

                        result.message shouldBe "엑셀 업로드 성공"
                        result.code shouldBe HttpStatus.OK.value()

                        verify {
                            mockStudentRepository.bulkUpdateStudentFields(
                                match { updates ->
                                    updates.size == 1 &&
                                        updates[0].id == 1L &&
                                        updates[0].name == "홍길동" &&
                                        updates[0].major == Major.SW_DEVELOPMENT &&
                                        updates[0].majorClub == majorClub &&
                                        updates[0].sex == Sex.MAN
                                },
                            )
                        }
                    }

                    it("STUDENT_UPDATED 이벤트의 old는 수정 전, new는 수정 후 값을 담는다") {
                        val eventSlot = slot<EventDispatchRequested>()
                        justRun {
                            mockApplicationEventPublisher.publishEvent(capture(eventSlot))
                        }

                        modifyStudentExcelService.execute(file)

                        verify(
                            exactly = 1,
                        ) {
                            mockApplicationEventPublisher.publishEvent(
                                match<EventDispatchRequested> {
                                    it.eventType ==
                                        EventType.STUDENT_UPDATED
                                },
                            )
                        }
                        val data = eventSlot.captured.data as EventChangedData
                        data.old.size shouldBe 1
                        data.new.size shouldBe 1

                        data.old[0].index shouldBe 0
                        data.new[0].index shouldBe 0

                        val old = data.old[0].obj as StudentEventObject
                        val new = data.new[0].obj as StudentEventObject

                        // 수정 전 값
                        old.name shouldBe "기존이름"
                        old.major shouldBe Major.AI.name
                        old.sex shouldBe Sex.WOMAN.name

                        // 엑셀로 덮어쓴 값
                        new.name shouldBe "홍길동"
                        new.major shouldBe Major.SW_DEVELOPMENT.name
                        new.sex shouldBe Sex.MAN.name
                        new.dormitoryRoom shouldBe 301
                        new.majorClubName shouldBe "SW개발동아리"
                        new.autonomousClubName shouldBe "창체동아리B"

                        // 엑셀이 수정하지 않는 학번과 이메일은 보존된다
                        new.studentNumber shouldBe old.studentNumber
                        new.email shouldBe old.email
                    }
                }

                context("학번이 중복될 때") {
                    val workbook = XSSFWorkbook()
                    val sheet1 = workbook.createSheet("1학년")
                    val header = sheet1.createRow(0)
                    val headerLabels =
                        listOf(
                            "학생명",
                            "학번",
                            "이메일",
                            "학과",
                            "전공동아리",
                            "창체동아리",
                            "호실",
                            "소속",
                            "자퇴 여부",
                            "성별",
                        )
                    headerLabels.forEachIndexed { idx, label -> header.createCell(idx).setCellValue(label) }

                    val row1 = sheet1.createRow(1)
                    row1.createCell(0).setCellValue("학생1")
                    row1.createCell(1).setCellValue("1101")
                    row1.createCell(2).setCellValue("s1@gsm.hs.kr")
                    row1.createCell(3).setCellValue("SW개발과")
                    row1.createCell(7).setCellValue("일반학생")
                    row1.createCell(8).setCellValue("남자")

                    val row2 = sheet1.createRow(2)
                    row2.createCell(0).setCellValue("학생2")
                    row2.createCell(1).setCellValue("1101")
                    row2.createCell(2).setCellValue("s2@gsm.hs.kr")
                    row2.createCell(3).setCellValue("SW개발과")
                    row2.createCell(7).setCellValue("일반학생")
                    row2.createCell(8).setCellValue("남자")

                    workbook.createSheet("2학년")
                    workbook.createSheet("3학년")

                    val output = ByteArrayOutputStream()
                    workbook.write(output)
                    workbook.close()

                    val file =
                        MockMultipartFile(
                            "file",
                            "students.xlsx",
                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                            output.toByteArray(),
                        )

                    it("ExpectedException이 발생해야 한다") {
                        val exception =
                            shouldThrow<ExpectedException> {
                                modifyStudentExcelService.execute(file)
                            }

                        exception.message shouldBe "엑셀 파일에 중복된 학번이 존재합니다."
                        exception.statusCode shouldBe HttpStatus.BAD_REQUEST
                    }
                }

                context("이메일이 중복될 때") {
                    val workbook = XSSFWorkbook()
                    val sheet1 = workbook.createSheet("1학년")
                    val header = sheet1.createRow(0)
                    val headerLabels =
                        listOf(
                            "학생명",
                            "학번",
                            "이메일",
                            "학과",
                            "전공동아리",
                            "창체동아리",
                            "호실",
                            "소속",
                            "자퇴 여부",
                            "성별",
                        )
                    headerLabels.forEachIndexed { idx, label -> header.createCell(idx).setCellValue(label) }

                    val row1 = sheet1.createRow(1)
                    row1.createCell(0).setCellValue("학생1")
                    row1.createCell(1).setCellValue("1101")
                    row1.createCell(2).setCellValue("duplicate@gsm.hs.kr")
                    row1.createCell(3).setCellValue("SW개발과")
                    row1.createCell(7).setCellValue("일반학생")
                    row1.createCell(8).setCellValue("남자")

                    val row2 = sheet1.createRow(2)
                    row2.createCell(0).setCellValue("학생2")
                    row2.createCell(1).setCellValue("1102")
                    row2.createCell(2).setCellValue("duplicate@gsm.hs.kr")
                    row2.createCell(3).setCellValue("SW개발과")
                    row2.createCell(7).setCellValue("일반학생")
                    row2.createCell(8).setCellValue("남자")

                    workbook.createSheet("2학년")
                    workbook.createSheet("3학년")

                    val output = ByteArrayOutputStream()
                    workbook.write(output)
                    workbook.close()

                    val file =
                        MockMultipartFile(
                            "file",
                            "students.xlsx",
                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                            output.toByteArray(),
                        )

                    it("ExpectedException이 발생해야 한다") {
                        val exception =
                            shouldThrow<ExpectedException> {
                                modifyStudentExcelService.execute(file)
                            }

                        exception.message shouldBe "엑셀 파일에 중복된 이메일이 존재합니다."
                        exception.statusCode shouldBe HttpStatus.BAD_REQUEST
                    }
                }

                context("이름과 이메일이 수식일 때") {
                    it("수식 문자열이 아니라 계산된 값으로 수정해야 한다") {
                        // Given
                        val excelBytes =
                            XSSFWorkbook(createValidExcelFile().inputStream()).use { workbook ->
                                val row = workbook.getSheet("1학년").getRow(1)
                                row.getCell(NAME_COL_IDX).cellFormula = "CONCATENATE(\"홍\",\"길동\")"
                                row.getCell(EMAIL_COL_IDX).cellFormula = "CONCATENATE(\"s\",B2,\"@gsm.hs.kr\")"
                                workbook.creationHelper.createFormulaEvaluator().evaluateAll()
                                ByteArrayOutputStream().also { workbook.write(it) }.toByteArray()
                            }
                        val student =
                            StudentJpaEntity().apply {
                                id = 1L
                                name = "기존이름"
                                studentNumber = StudentNumber(1, 1, 1)
                                email = "s1101@gsm.hs.kr"
                                major = Major.SW_DEVELOPMENT
                                role = StudentRole.GENERAL_STUDENT
                                sex = Sex.MAN
                            }
                        val majorClub =
                            ClubJpaEntity().apply {
                                id = 1L
                                name = "SW개발동아리"
                                type = ClubType.MAJOR_CLUB
                            }
                        val autonomousClub =
                            ClubJpaEntity().apply {
                                id = 3L
                                name = "창체동아리B"
                                type = ClubType.AUTONOMOUS_CLUB
                            }
                        every { mockStudentRepository.findAllStudents() } returns listOf(student)
                        every { mockClubRepository.findAllByNameInAndType(any(), ClubType.MAJOR_CLUB) } returns listOf(majorClub)
                        every { mockClubRepository.findAllByNameInAndType(any(), ClubType.AUTONOMOUS_CLUB) } returns
                            listOf(autonomousClub)
                        every { mockStudentRepository.bulkUpdateStudentFields(any<List<StudentBulkUpdateDto>>()) } just Runs
                        every { mockStudentRepository.bulkUpdateEmails(any()) } just Runs

                        // When
                        modifyStudentExcelService.execute(MockMultipartFile("file", "students.xlsx", null, excelBytes))

                        // Then
                        verify { mockStudentRepository.bulkUpdateStudentFields(match { it.single().name == "홍길동" }) }
                        verify { mockStudentRepository.bulkUpdateEmails(mapOf(1L to "s1101@gsm.hs.kr")) }
                    }
                }

                context("이름이나 이메일의 글자 수를 확인할 때") {
                    fun createFile(
                        nameLength: Int,
                        emailLength: Int,
                    ) = MockMultipartFile(
                        "file",
                        "students.xlsx",
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                        createValidExcelFile(
                            name = "가".repeat(nameLength),
                            email = "@gsm.hs.kr".padStart(emailLength, 'a'),
                        ),
                    )

                    it("이름이 30자를 넘으면 거부해야 한다") {
                        val exception =
                            shouldThrow<ExpectedException> {
                                modifyStudentExcelService.execute(createFile(nameLength = 31, emailLength = 50))
                            }

                        exception.message shouldBe "학생 이름은 30자를 넘을 수 없습니다."
                        exception.statusCode shouldBe HttpStatus.BAD_REQUEST
                    }

                    it("이메일이 50자를 넘으면 거부해야 한다") {
                        val exception =
                            shouldThrow<ExpectedException> {
                                modifyStudentExcelService.execute(createFile(nameLength = 30, emailLength = 51))
                            }

                        exception.message shouldBe "이메일은 50자를 넘을 수 없습니다."
                        exception.statusCode shouldBe HttpStatus.BAD_REQUEST
                    }

                    it("이름 30자와 이메일 50자는 글자 수 검사를 통과해야 한다") {
                        every { mockStudentRepository.findAllStudents() } returns emptyList()

                        val exception =
                            shouldThrow<ExpectedException> {
                                modifyStudentExcelService.execute(createFile(nameLength = 30, emailLength = 50))
                            }

                        exception.message shouldBe "데이터베이스에 존재하지 않는 학번이 포함되어 있습니다."
                    }
                }

                context("모든 학번이 비어있을 때") {
                    val workbook = XSSFWorkbook()
                    workbook.createSheet("1학년").createRow(0)
                    workbook.createSheet("2학년").createRow(0)
                    workbook.createSheet("3학년").createRow(0)

                    val output = ByteArrayOutputStream()
                    workbook.write(output)
                    workbook.close()

                    val file =
                        MockMultipartFile(
                            "file",
                            "students.xlsx",
                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                            output.toByteArray(),
                        )

                    it("ExpectedException이 발생해야 한다") {
                        val exception =
                            shouldThrow<ExpectedException> {
                                modifyStudentExcelService.execute(file)
                            }

                        exception.message shouldBe "엑셀 내 모든 학번이 비어있습니다."
                        exception.statusCode shouldBe HttpStatus.BAD_REQUEST
                    }
                }

                context("지원하지 않는 파일 형식일 때") {
                    val file =
                        MockMultipartFile(
                            "file",
                            "students.pdf",
                            "application/pdf",
                            "dummy content".toByteArray(),
                        )

                    it("ExpectedException이 발생해야 한다") {
                        val exception =
                            shouldThrow<ExpectedException> {
                                modifyStudentExcelService.execute(file)
                            }

                        exception.message shouldBe "지원하지 않는 파일 형식입니다."
                        exception.statusCode shouldBe HttpStatus.UNSUPPORTED_MEDIA_TYPE
                    }
                }

                context("시트 개수가 3개가 아닐 때") {
                    val workbook = XSSFWorkbook()
                    workbook.createSheet("1학년")
                    workbook.createSheet("2학년")

                    val output = ByteArrayOutputStream()
                    workbook.write(output)
                    workbook.close()

                    val file =
                        MockMultipartFile(
                            "file",
                            "students.xlsx",
                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                            output.toByteArray(),
                        )

                    it("ExpectedException이 발생해야 한다") {
                        val exception =
                            shouldThrow<ExpectedException> {
                                modifyStudentExcelService.execute(file)
                            }

                        exception.message shouldBe "시트는 1학년, 2학년, 3학년으로 구성되어 있어야 합니다."
                        exception.statusCode shouldBe HttpStatus.BAD_REQUEST
                    }
                }

                context("시트 이름이 올바르지 않을 때") {
                    val workbook = XSSFWorkbook()
                    workbook.createSheet("첫학년")
                    workbook.createSheet("2학년")
                    workbook.createSheet("3학년")

                    val output = ByteArrayOutputStream()
                    workbook.write(output)
                    workbook.close()

                    val file =
                        MockMultipartFile(
                            "file",
                            "students.xlsx",
                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                            output.toByteArray(),
                        )

                    it("ExpectedException이 발생해야 한다") {
                        val exception =
                            shouldThrow<ExpectedException> {
                                modifyStudentExcelService.execute(file)
                            }

                        exception.message shouldBe "시트는 1학년, 2학년, 3학년으로 구성되어 있어야 합니다."
                        exception.statusCode shouldBe HttpStatus.BAD_REQUEST
                    }
                }

                context("DB에 없는 학번이 Excel에 존재할 때") {
                    val excelBytes = createValidExcelFile()
                    val file =
                        MockMultipartFile(
                            "file",
                            "students.xlsx",
                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                            excelBytes,
                        )

                    beforeEach {
                        every { mockStudentRepository.findAllStudents() } returns emptyList()
                    }

                    it("ExpectedException이 발생해야 한다") {
                        val exception =
                            shouldThrow<ExpectedException> {
                                modifyStudentExcelService.execute(file)
                            }

                        exception.message shouldBe "데이터베이스에 존재하지 않는 학번이 포함되어 있습니다."
                        exception.statusCode shouldBe HttpStatus.BAD_REQUEST
                    }
                }

                context("Excel에 없는 학번이 DB에 존재할 때") {
                    val excelBytes = createValidExcelFile()
                    val file =
                        MockMultipartFile(
                            "file",
                            "students.xlsx",
                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                            excelBytes,
                        )

                    val student1 =
                        StudentJpaEntity().apply {
                            studentNumber = StudentNumber(1, 1, 1)
                        }

                    val student2 =
                        StudentJpaEntity().apply {
                            studentNumber = StudentNumber(2, 2, 2)
                        }

                    beforeEach {
                        every { mockStudentRepository.findAllStudents() } returns listOf(student1, student2)
                    }

                    it("ExpectedException이 발생해야 한다") {
                        val exception =
                            shouldThrow<ExpectedException> {
                                modifyStudentExcelService.execute(file)
                            }

                        exception.message shouldBe "엑셀 파일에 존재하지 않는 학번이 있습니다."
                        exception.statusCode shouldBe HttpStatus.BAD_REQUEST
                    }
                }

                context("학번은 같지만 이메일이 DB와 다를 때") {
                    val file =
                        MockMultipartFile(
                            "file",
                            "students.xlsx",
                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                            createValidExcelFile(),
                        )

                    beforeEach {
                        every { mockStudentRepository.findAllStudents() } returns
                            listOf(
                                StudentJpaEntity().apply {
                                    id = 1L
                                    name = "김철수"
                                    studentNumber = StudentNumber(1, 1, 1)
                                    email = "kim@gsm.hs.kr"
                                },
                            )
                    }

                    it("다른 학생의 정보를 덮어쓰지 않고 거부해야 한다") {
                        val exception =
                            shouldThrow<ExpectedException> {
                                modifyStudentExcelService.execute(file)
                            }

                        exception.message shouldBe
                            "학번과 이메일이 등록된 학생 정보와 일치하지 않습니다. 학번과 이메일은 엑셀로 변경할 수 없습니다."
                        exception.statusCode shouldBe HttpStatus.BAD_REQUEST
                        verify(exactly = 0) { mockStudentRepository.bulkUpdateStudentFields(any()) }
                        verify(exactly = 0) { mockApplicationEventPublisher.publishEvent(any<EventDispatchRequested>()) }
                    }
                }

                context("존재하지 않는 전공동아리를 참조할 때") {
                    val excelBytes = createValidExcelFile()
                    val file =
                        MockMultipartFile(
                            "file",
                            "students.xlsx",
                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                            excelBytes,
                        )

                    val existingStudent =
                        StudentJpaEntity().apply {
                            studentNumber = StudentNumber(1, 1, 1)
                            email = "hong@gsm.hs.kr"
                        }

                    beforeEach {
                        every { mockStudentRepository.findAllStudents() } returns listOf(existingStudent)
                        every { mockClubRepository.findAllByNameInAndType(any(), ClubType.MAJOR_CLUB) } returns emptyList()
                        every { mockClubRepository.findAllByNameInAndType(any(), ClubType.AUTONOMOUS_CLUB) } returns
                            emptyList()
                    }

                    it("ExpectedException이 발생해야 한다") {
                        val exception =
                            shouldThrow<ExpectedException> {
                                modifyStudentExcelService.execute(file)
                            }

                        exception.message shouldBe "존재하지 않는 전공동아리입니다."
                        exception.statusCode shouldBe HttpStatus.BAD_REQUEST
                    }
                }

                context("잘못된 학과 값일 때") {
                    val workbook = XSSFWorkbook()
                    val sheet1 = workbook.createSheet("1학년")
                    val header = sheet1.createRow(0)
                    val headerLabels =
                        listOf(
                            "학생명",
                            "학번",
                            "이메일",
                            "학과",
                            "전공동아리",
                            "창체동아리",
                            "호실",
                            "소속",
                            "자퇴 여부",
                            "성별",
                        )
                    headerLabels.forEachIndexed { idx, label -> header.createCell(idx).setCellValue(label) }

                    val row1 = sheet1.createRow(1)
                    row1.createCell(0).setCellValue("홍길동")
                    row1.createCell(1).setCellValue("1101")
                    row1.createCell(2).setCellValue("hong@gsm.hs.kr")
                    row1.createCell(3).setCellValue("잘못된학과")
                    row1.createCell(7).setCellValue("일반학생")
                    row1.createCell(8).setCellValue("남자")

                    workbook.createSheet("2학년")
                    workbook.createSheet("3학년")

                    val output = ByteArrayOutputStream()
                    workbook.write(output)
                    workbook.close()

                    val file =
                        MockMultipartFile(
                            "file",
                            "students.xlsx",
                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                            output.toByteArray(),
                        )

                    it("ExpectedException이 발생해야 한다") {
                        val exception =
                            shouldThrow<ExpectedException> {
                                modifyStudentExcelService.execute(file)
                            }

                        exception.message shouldBe "학과는 'SW개발과', '스마트IoT과', '인공지능과' 중 하나여야 합니다."
                        exception.statusCode shouldBe HttpStatus.BAD_REQUEST
                    }
                }

                context("잘못된 소속 값일 때") {
                    val workbook = XSSFWorkbook()
                    val sheet1 = workbook.createSheet("1학년")
                    val header = sheet1.createRow(0)
                    val headerLabels =
                        listOf(
                            "학생명",
                            "학번",
                            "이메일",
                            "학과",
                            "전공동아리",
                            "창체동아리",
                            "호실",
                            "소속",
                            "자퇴 여부",
                            "성별",
                        )
                    headerLabels.forEachIndexed { idx, label -> header.createCell(idx).setCellValue(label) }

                    val row1 = sheet1.createRow(1)
                    row1.createCell(0).setCellValue("홍길동")
                    row1.createCell(1).setCellValue("1101")
                    row1.createCell(2).setCellValue("hong@gsm.hs.kr")
                    row1.createCell(3).setCellValue("SW개발과")
                    row1.createCell(7).setCellValue("잘못된소속")
                    row1.createCell(8).setCellValue("남자")

                    workbook.createSheet("2학년")
                    workbook.createSheet("3학년")

                    val output = ByteArrayOutputStream()
                    workbook.write(output)
                    workbook.close()

                    val file =
                        MockMultipartFile(
                            "file",
                            "students.xlsx",
                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                            output.toByteArray(),
                        )

                    it("ExpectedException이 발생해야 한다") {
                        val exception =
                            shouldThrow<ExpectedException> {
                                modifyStudentExcelService.execute(file)
                            }

                        exception.message shouldBe "소속은 '일반학생', '기숙사자치위원회', '학생회' 중 하나여야 합니다."
                        exception.statusCode shouldBe HttpStatus.BAD_REQUEST
                    }
                }

                context("소속이 졸업생이나 자퇴생일 때") {
                    fun createFile(
                        role: StudentRole,
                        major: String = "SW개발과",
                    ) = MockMultipartFile(
                        "file",
                        "students.xlsx",
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                        createValidExcelFile(role.value, major),
                    )

                    fun stubStudent(currentRole: StudentRole) {
                        val student =
                            StudentJpaEntity().apply {
                                id = 1L
                                name = "홍길동"
                                studentNumber = StudentNumber(1, 1, 1)
                                email = "hong@gsm.hs.kr"
                                major = Major.SW_DEVELOPMENT
                                role = currentRole
                                sex = Sex.MAN
                            }
                        val majorClub =
                            ClubJpaEntity().apply {
                                id = 1L
                                name = "SW개발동아리"
                                type = ClubType.MAJOR_CLUB
                            }
                        val autonomousClub =
                            ClubJpaEntity().apply {
                                id = 3L
                                name = "창체동아리B"
                                type = ClubType.AUTONOMOUS_CLUB
                            }

                        every { mockStudentRepository.findAllStudents() } returns listOf(student)
                        every { mockClubRepository.findAllByNameInAndType(any(), ClubType.MAJOR_CLUB) } returns listOf(majorClub)
                        every { mockClubRepository.findAllByNameInAndType(any(), ClubType.AUTONOMOUS_CLUB) } returns
                            listOf(autonomousClub)
                        every { mockStudentRepository.bulkUpdateStudentFields(any<List<StudentBulkUpdateDto>>()) } just Runs
                    }

                    listOf(StudentRole.GRADUATE, StudentRole.WITHDRAWN).forEach { newRole ->
                        it("재학생을 ${newRole.value}으로 변경하면 거부하고 아무것도 수정하지 않아야 한다") {
                            stubStudent(StudentRole.GENERAL_STUDENT)

                            val exception =
                                shouldThrow<ExpectedException> {
                                    modifyStudentExcelService.execute(createFile(newRole))
                                }

                            exception.message shouldBe "졸업생이나 자퇴생으로의 소속 변경은 전용 API를 사용해야 합니다."
                            exception.statusCode shouldBe HttpStatus.BAD_REQUEST
                            verify(exactly = 0) { mockStudentRepository.bulkUpdateStudentFields(any()) }
                            verify(exactly = 0) { mockApplicationEventPublisher.publishEvent(any<EventDispatchRequested>()) }
                        }
                    }

                    it("이미 자퇴생인 학생의 소속이 그대로면 업로드에 성공해야 한다") {
                        stubStudent(StudentRole.WITHDRAWN)

                        val result = modifyStudentExcelService.execute(createFile(StudentRole.WITHDRAWN))

                        result.code shouldBe HttpStatus.OK.value()
                        verify(exactly = 1) {
                            mockStudentRepository.bulkUpdateStudentFields(match { it.single().role == StudentRole.WITHDRAWN })
                        }
                    }

                    it("이미 자퇴생인 학생의 학과가 비어 있어도 업로드에 성공해야 한다") {
                        stubStudent(StudentRole.WITHDRAWN)

                        val result = modifyStudentExcelService.execute(createFile(StudentRole.WITHDRAWN, major = ""))

                        result.code shouldBe HttpStatus.OK.value()
                        verify(exactly = 1) {
                            mockStudentRepository.bulkUpdateStudentFields(match { it.single().major == null })
                        }
                    }

                    it("재학생의 학과가 비어 있으면 거부해야 한다") {
                        stubStudent(StudentRole.GENERAL_STUDENT)

                        val exception =
                            shouldThrow<ExpectedException> {
                                modifyStudentExcelService.execute(createFile(StudentRole.GENERAL_STUDENT, major = ""))
                            }

                        exception.message shouldBe "필수 항목이 비어있습니다."
                        verify(exactly = 0) { mockStudentRepository.bulkUpdateStudentFields(any()) }
                    }
                }

                context("잘못된 성별 값일 때") {
                    val workbook = XSSFWorkbook()
                    val sheet1 = workbook.createSheet("1학년")
                    val header = sheet1.createRow(0)
                    val headerLabels =
                        listOf(
                            "학생명",
                            "학번",
                            "이메일",
                            "학과",
                            "전공동아리",
                            "창체동아리",
                            "호실",
                            "소속",
                            "성별",
                        )
                    headerLabels.forEachIndexed { idx, label -> header.createCell(idx).setCellValue(label) }

                    val row1 = sheet1.createRow(1)
                    row1.createCell(0).setCellValue("홍길동")
                    row1.createCell(1).setCellValue("1101")
                    row1.createCell(2).setCellValue("hong@gsm.hs.kr")
                    row1.createCell(3).setCellValue("SW개발과")
                    row1.createCell(7).setCellValue("일반학생")
                    row1.createCell(8).setCellValue("기타")

                    workbook.createSheet("2학년")
                    workbook.createSheet("3학년")

                    val output = ByteArrayOutputStream()
                    workbook.write(output)
                    workbook.close()

                    val file =
                        MockMultipartFile(
                            "file",
                            "students.xlsx",
                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                            output.toByteArray(),
                        )

                    it("ExpectedException이 발생해야 한다") {
                        val exception =
                            shouldThrow<ExpectedException> {
                                modifyStudentExcelService.execute(file)
                            }

                        exception.message shouldBe "성별은 '남자' 또는 '여자'여야 합니다."
                        exception.statusCode shouldBe HttpStatus.BAD_REQUEST
                    }
                }

                context("학번 범위가 올바르지 않을 때") {
                    val workbook = XSSFWorkbook()
                    val sheet1 = workbook.createSheet("1학년")
                    val header = sheet1.createRow(0)
                    val headerLabels =
                        listOf(
                            "학생명",
                            "학번",
                            "이메일",
                            "학과",
                            "전공동아리",
                            "창체동아리",
                            "호실",
                            "소속",
                            "자퇴 여부",
                            "성별",
                        )
                    headerLabels.forEachIndexed { idx, label -> header.createCell(idx).setCellValue(label) }

                    val row1 = sheet1.createRow(1)
                    row1.createCell(0).setCellValue("홍길동")
                    row1.createCell(1).setCellValue("9999")
                    row1.createCell(2).setCellValue("hong@gsm.hs.kr")
                    row1.createCell(3).setCellValue("SW개발과")
                    row1.createCell(7).setCellValue("일반학생")
                    row1.createCell(8).setCellValue("남자")

                    workbook.createSheet("2학년")
                    workbook.createSheet("3학년")

                    val output = ByteArrayOutputStream()
                    workbook.write(output)
                    workbook.close()

                    val file =
                        MockMultipartFile(
                            "file",
                            "students.xlsx",
                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                            output.toByteArray(),
                        )

                    it("ExpectedException이 발생해야 한다") {
                        val exception =
                            shouldThrow<ExpectedException> {
                                modifyStudentExcelService.execute(file)
                            }

                        exception.message shouldBe "학번이 올바르지 않습니다."
                        exception.statusCode shouldBe HttpStatus.BAD_REQUEST
                    }
                }
            }
        }
    })
