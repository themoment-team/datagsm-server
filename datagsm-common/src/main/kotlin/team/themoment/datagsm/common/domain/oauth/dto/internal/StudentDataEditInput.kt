package team.themoment.datagsm.common.domain.oauth.dto.internal

import team.themoment.datagsm.common.domain.oauth.dto.request.OauthAuthorizeSubmitReqDto

data class StudentDataEditInput(
    val studentGrade: Int? = null,
    val studentClass: Int? = null,
    val studentNumber: Int? = null,
    val dormitoryRoomNumber: Int? = null,
    val majorClubId: Long? = null,
    val autonomousClubId: Long? = null,
) {
    companion object {
        fun from(reqDto: OauthAuthorizeSubmitReqDto): StudentDataEditInput =
            StudentDataEditInput(
                studentGrade = reqDto.studentGrade,
                studentClass = reqDto.studentClass,
                studentNumber = reqDto.studentNumber,
                dormitoryRoomNumber = reqDto.dormitoryRoomNumber,
                majorClubId = reqDto.majorClubId,
                autonomousClubId = reqDto.autonomousClubId,
            )
    }
}
