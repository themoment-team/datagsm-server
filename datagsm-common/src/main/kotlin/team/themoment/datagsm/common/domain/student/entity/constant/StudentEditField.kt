package team.themoment.datagsm.common.domain.student.entity.constant

import team.themoment.datagsm.ksp.annotation.SdkExport

@SdkExport
enum class StudentEditField(
    val key: String,
) {
    DORMITORY_ROOM_NUMBER("dormitoryRoomNumber"),
    MAJOR_CLUB("majorClubId"),
    AUTONOMOUS_CLUB("autonomousClubId"),
    ;

    companion object {
        fun selected(
            requestedRoomNumber: Int?,
            changeMajorClub: Boolean,
            changeAutonomousClub: Boolean,
        ): List<StudentEditField> =
            buildList {
                if (requestedRoomNumber != null) add(DORMITORY_ROOM_NUMBER)
                if (changeMajorClub) add(MAJOR_CLUB)
                if (changeAutonomousClub) add(AUTONOMOUS_CLUB)
            }
    }
}
