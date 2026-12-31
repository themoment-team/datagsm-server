package team.themoment.datagsm.web.domain.student.service.impl

import org.apache.poi.hssf.usermodel.HSSFWorkbook
import org.apache.poi.ss.usermodel.DataFormatter
import org.apache.poi.ss.usermodel.Row
import org.apache.poi.xssf.usermodel.XSSFWorkbook
import org.springframework.context.ApplicationEventPublisher
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.multipart.MultipartFile
import team.themoment.datagsm.common.domain.club.entity.constant.ClubType
import team.themoment.datagsm.common.domain.club.repository.ClubJpaRepository
import team.themoment.datagsm.common.domain.event.dto.internal.EventDispatchRequested
import team.themoment.datagsm.common.domain.event.dto.payload.EventChangeItem
import team.themoment.datagsm.common.domain.event.dto.payload.EventChangedData
import team.themoment.datagsm.common.domain.event.dto.payload.StudentEventObject
import team.themoment.datagsm.common.domain.event.entity.constant.EventType
import team.themoment.datagsm.common.domain.student.dto.internal.ExcelColumnDto
import team.themoment.datagsm.common.domain.student.dto.internal.ExcelRowDto
import team.themoment.datagsm.common.domain.student.dto.internal.StudentBulkUpdateDto
import team.themoment.datagsm.common.domain.student.entity.DormitoryRoomNumber
import team.themoment.datagsm.common.domain.student.entity.StudentJpaEntity
import team.themoment.datagsm.common.domain.student.entity.constant.Major
import team.themoment.datagsm.common.domain.student.entity.constant.Sex
import team.themoment.datagsm.common.domain.student.entity.constant.StudentRole
import team.themoment.datagsm.common.domain.student.repository.StudentJpaRepository
import team.themoment.datagsm.web.domain.student.service.ModifyStudentExcelService
import team.themoment.sdk.exception.ExpectedException
import team.themoment.sdk.response.CommonApiResponse

@Service
class ModifyStudentExcelServiceImpl(
    private val studentJpaRepository: StudentJpaRepository,
    private val clubJpaRepository: ClubJpaRepository,
    private val applicationEventPublisher: ApplicationEventPublisher,
) : ModifyStudentExcelService {
    private val dataFormatter = DataFormatter().apply { setUseCachedValuesForFormulaCells(true) }

    @Transactional
    override fun execute(file: MultipartFile): CommonApiResponse<Nothing> {
        val excelData: List<ExcelColumnDto> = queryExcelData(file).flatMap { it.columns }
        val studentNumbers =
            excelData
                .sortedBy { it.number }
                .map { it.number }
        val studentEmails =
            excelData
                .map { it.email }

        if (studentNumbers.isEmpty()) {
            throw ExpectedException(
                "엑셀 내 모든 학번이 비어있습니다.",
                HttpStatus.BAD_REQUEST,
            )
        }

        if (excelData.any { it.name.length > 30 }) {
            throw ExpectedException("학생 이름은 30자를 넘을 수 없습니다.", HttpStatus.BAD_REQUEST)
        }
        if (excelData.any { it.email.length > 50 }) {
            throw ExpectedException("이메일은 50자를 넘을 수 없습니다.", HttpStatus.BAD_REQUEST)
        }

        val duplicatesStudentNumber =
            studentNumbers
                .groupingBy { it }
                .eachCount()
                .filter { it.value > 1 }
                .keys
        if (duplicatesStudentNumber.isNotEmpty()) {
            throw ExpectedException(
                "엑셀 파일에 중복된 학번이 존재합니다.",
                HttpStatus.BAD_REQUEST,
            )
        }

        val duplicatesEmail =
            studentEmails
                .groupingBy { it }
                .eachCount()
                .filter { it.value > 1 }
                .keys
        if (duplicatesEmail.isNotEmpty()) {
            throw ExpectedException(
                "엑셀 파일에 중복된 이메일이 존재합니다.",
                HttpStatus.BAD_REQUEST,
            )
        }

        val existingStudents =
            studentJpaRepository
                .findAllStudents()
                .filter { it.studentNumber?.fullStudentNumber != null }
                .associateBy { it.studentNumber?.fullStudentNumber!! }

        val dbStudentNumbers = existingStudents.keys
        val excelStudentNumbers = studentNumbers.toSet()

        val missingInDb = excelStudentNumbers - dbStudentNumbers
        if (missingInDb.isNotEmpty()) {
            throw ExpectedException(
                "데이터베이스에 존재하지 않는 학번이 포함되어 있습니다.",
                HttpStatus.BAD_REQUEST,
            )
        }
        val extraInDb = dbStudentNumbers - excelStudentNumbers
        if (extraInDb.isNotEmpty()) {
            throw ExpectedException(
                "엑셀 파일에 존재하지 않는 학번이 있습니다.",
                HttpStatus.BAD_REQUEST,
            )
        }

        val majorClubs = excelData.mapNotNull { it.majorClub }.distinct()
        val autonomousClubs = excelData.mapNotNull { it.autonomousClub }.distinct()

        val existingMajorClubs =
            if (majorClubs.isEmpty()) {
                emptyMap()
            } else {
                clubJpaRepository
                    .findAllByNameInAndType(majorClubs, ClubType.MAJOR_CLUB)
                    .associateBy { it.name }
            }
        val existingAutonomousClubs =
            if (autonomousClubs.isEmpty()) {
                emptyMap()
            } else {
                clubJpaRepository
                    .findAllByNameInAndType(autonomousClubs, ClubType.AUTONOMOUS_CLUB)
                    .associateBy { it.name }
            }

        val bulkUpdates =
            excelData.mapNotNull { dto ->
                dto.number?.let { number ->
                    val student = existingStudents.getValue(number)
                    validateRoleChange(student.role, dto.role)
                    val majorClub =
                        dto.majorClub?.let { clubName ->
                            existingMajorClubs[clubName]
                                ?: throw ExpectedException("존재하지 않는 전공동아리입니다.", HttpStatus.BAD_REQUEST)
                        }
                    val autonomousClub =
                        dto.autonomousClub?.let { clubName ->
                            existingAutonomousClubs[clubName]
                                ?: throw ExpectedException("존재하지 않는 창체동아리입니다.", HttpStatus.BAD_REQUEST)
                        }
                    StudentBulkUpdateDto(
                        id = student.id!!,
                        name = dto.name,
                        major = dto.major,
                        majorClub = majorClub,
                        autonomousClub = autonomousClub,
                        dormitoryRoomNumber = dto.dormitoryRoomNumber,
                        role = dto.role,
                        sex = dto.sex,
                    )
                }
            }

        val studentsById = existingStudents.values.associateBy { it.id!! }
        val oldObjects =
            bulkUpdates.map { update ->
                generateStudentEventObject(studentsById.getValue(update.id))
            }

        studentJpaRepository.bulkUpdateStudentFields(bulkUpdates)

        val emailUpdates =
            excelData
                .mapNotNull { dto ->
                    dto.number?.let { number ->
                        existingStudents[number]?.id?.let { id -> id to dto.email }
                    }
                }.toMap()
        studentJpaRepository.bulkUpdateEmails(emailUpdates)

        val newObjects =
            bulkUpdates.mapIndexed { index, update ->
                oldObjects[index].copy(
                    name = update.name,
                    email = emailUpdates.getValue(update.id),
                    sex = update.sex.name,
                    major = update.major?.name,
                    role = update.role.name,
                    dormitoryFloor = update.dormitoryRoomNumber?.let { DormitoryRoomNumber(it).dormitoryRoomFloor },
                    dormitoryRoom = update.dormitoryRoomNumber,
                    majorClubName = update.majorClub?.name,
                    autonomousClubName = update.autonomousClub?.name,
                )
            }

        val changed = oldObjects.indices.filter { oldObjects[it] != newObjects[it] }
        if (changed.isNotEmpty()) {
            val olds = changed.mapIndexed { index, i -> EventChangeItem(index, oldObjects[i]) }
            val news = changed.mapIndexed { index, i -> EventChangeItem(index, newObjects[i]) }
            applicationEventPublisher.publishEvent(
                EventDispatchRequested(
                    EventType.STUDENT_UPDATED,
                    EventChangedData(old = olds, new = news),
                ),
            )
        }

        return CommonApiResponse.success("엑셀 업로드 성공")
    }

    private fun queryExcelData(file: MultipartFile): List<ExcelRowDto> {
        val workbook =
            file.inputStream.use { inputStream ->
                when (file.originalFilename?.substringAfterLast(".")) {
                    "xlsx" -> XSSFWorkbook(inputStream)
                    "xls" -> HSSFWorkbook(inputStream)
                    else -> throw ExpectedException("지원하지 않는 파일 형식입니다.", HttpStatus.UNSUPPORTED_MEDIA_TYPE)
                }
            }

        workbook.use { workbook ->
            if (
                workbook.numberOfSheets != 3 ||
                !workbook.getSheetAt(0).sheetName.equals("1학년") ||
                !workbook.getSheetAt(1).sheetName.equals("2학년") ||
                !workbook.getSheetAt(2).sheetName.equals("3학년")
            ) {
                throw ExpectedException(
                    "시트는 1학년, 2학년, 3학년으로 구성되어 있어야 합니다.",
                    HttpStatus.BAD_REQUEST,
                )
            }
            val data = mutableListOf<ExcelRowDto>()
            for (i: Int in 0..2) {
                val sheet = workbook.getSheetAt(i)
                val excelRowDto =
                    ExcelRowDto(
                        sheet.drop(1).map { row ->
                            ExcelColumnDto(
                                name = getRequiredString(row, 0, "학생 이름"),
                                number = checkStudentNumber(getRequiredInt(row, 1, "학번")),
                                email = getRequiredString(row, 2, "이메일"),
                                major = getMajor(row),
                                majorClub = getOptionalString(row, 4),
                                autonomousClub = getOptionalString(row, 5),
                                dormitoryRoomNumber = getOptionalInt(row, 6),
                                role =
                                    StudentRole.fromRole(getRequiredString(row, 7, "소속"))
                                        ?: throw ExpectedException(
                                            "소속은 '일반학생', '기숙사자치위원회', '학생회' 중 하나여야 합니다.",
                                            HttpStatus.BAD_REQUEST,
                                        ),
                                sex =
                                    Sex.fromSex(getRequiredString(row, 8, "성별"))
                                        ?: throw ExpectedException(
                                            "성별은 '남자' 또는 '여자'여야 합니다.",
                                            HttpStatus.BAD_REQUEST,
                                        ),
                            )
                        },
                    )
                data.add(excelRowDto)
            }
            return data.toList()
        }
    }

    /** 다운로드한 파일에는 학번이 남은 자퇴생이 포함될 수 있으므로 역할이 그대로인 행은 허용한다 */
    private fun validateRoleChange(
        currentRole: StudentRole,
        newRole: StudentRole,
    ) {
        if (currentRole == newRole) return
        if (newRole == StudentRole.GRADUATE || newRole == StudentRole.WITHDRAWN) {
            throw ExpectedException("졸업생이나 자퇴생으로의 소속 변경은 전용 API를 사용해야 합니다.", HttpStatus.BAD_REQUEST)
        }
    }

    /** 학생 생성 API로 등록한 자퇴생은 학번만 있고 학과가 없을 수 있으므로 자퇴생 행은 빈 학과를 허용한다 */
    private fun getMajor(row: Row): Major? {
        val isWithdrawn = getOptionalString(row, 7) == StudentRole.WITHDRAWN.value
        if (isWithdrawn && getOptionalString(row, 3) == null) return null

        return Major.fromMajor(getRequiredString(row, 3, "학과"))
            ?: throw ExpectedException(
                "학과는 'SW개발과', '스마트IoT과', '인공지능과' 중 하나여야 합니다.",
                HttpStatus.BAD_REQUEST,
            )
    }

    private fun getCellValue(
        row: Row,
        columnIndex: Int,
    ): String {
        val cell = row.getCell(columnIndex) ?: return ""
        return dataFormatter.formatCellValue(cell).trim()
    }

    private fun getRequiredString(
        row: Row,
        columnIndex: Int,
        fieldName: String,
    ): String =
        getCellValue(row, columnIndex)
            .takeIf { it.isNotBlank() }
            ?: throw ExpectedException(
                "필수 항목이 비어있습니다.",
                HttpStatus.BAD_REQUEST,
            )

    private fun getOptionalString(
        row: Row,
        columnIndex: Int,
    ): String? =
        getCellValue(row, columnIndex)
            .takeIf { it.isNotBlank() }

    private fun getRequiredInt(
        row: Row,
        columnIndex: Int,
        fieldName: String,
    ): Int =
        getCellValue(row, columnIndex).toIntOrNull()
            ?: throw ExpectedException(
                "필수 항목이 비어있습니다.",
                HttpStatus.BAD_REQUEST,
            )

    private fun getOptionalInt(
        row: Row,
        columnIndex: Int,
    ): Int? =
        getCellValue(row, columnIndex)
            .toIntOrNull()

    private fun checkStudentNumber(studentNumber: Int?): Int {
        studentNumber ?: throw ExpectedException("학번이 비어있습니다.", HttpStatus.BAD_REQUEST)
        if (studentNumber !in 1101..3418) throw ExpectedException("학번이 올바르지 않습니다.", HttpStatus.BAD_REQUEST)
        if (studentNumber / 100 % 10 !in 1..4) throw ExpectedException("반은 1~4반이여야 합니다.", HttpStatus.BAD_REQUEST)
        return studentNumber
    }

    private fun generateStudentEventObject(student: StudentJpaEntity): StudentEventObject =
        StudentEventObject(
            studentId = student.id!!,
            name = student.name,
            email = student.email,
            sex = student.sex.name,
            grade = student.studentNumber?.studentGrade,
            classNum = student.studentNumber?.studentClass,
            number = student.studentNumber?.studentNumber,
            studentNumber = student.studentNumber?.fullStudentNumber,
            major = student.major?.name,
            specialty = student.specialty,
            role = student.role.name,
            dormitoryFloor = student.dormitoryRoomNumber?.dormitoryRoomFloor,
            dormitoryRoom = student.dormitoryRoomNumber?.dormitoryRoomNumber,
            majorClubName = student.majorClub?.name,
            autonomousClubName = student.autonomousClub?.name,
            githubId = student.githubId,
        )
}
