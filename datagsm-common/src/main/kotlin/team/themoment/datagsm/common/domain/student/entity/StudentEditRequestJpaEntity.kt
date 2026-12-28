package team.themoment.datagsm.common.domain.student.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import org.hibernate.annotations.DynamicUpdate
import team.themoment.datagsm.common.domain.student.entity.constant.StudentEditField
import team.themoment.datagsm.common.domain.student.entity.constant.StudentEditStatus
import java.time.LocalDateTime

@Entity
@Table(name = "tb_student_edit_request")
@DynamicUpdate
class StudentEditRequestJpaEntity {
    @field:Id
    @field:GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null

    @field:ManyToOne(fetch = FetchType.LAZY, optional = false)
    @field:JoinColumn(name = "student_id", nullable = false)
    lateinit var student: StudentJpaEntity

    @field:Column(name = "original_room_number")
    var originalRoomNumber: Int? = null

    @field:Column(name = "requested_room_number")
    var requestedRoomNumber: Int? = null

    // 동아리 해제 신청과 미선택을 구분하고, 삭제된 동아리도 이력에서 표시한다.
    @field:Column(name = "change_major_club", nullable = false)
    var changeMajorClub: Boolean = false

    @field:Column(name = "original_major_club_id")
    var originalMajorClubId: Long? = null

    @field:Column(name = "original_major_club_name", length = 50)
    var originalMajorClubName: String? = null

    @field:Column(name = "requested_major_club_id")
    var requestedMajorClubId: Long? = null

    @field:Column(name = "requested_major_club_name", length = 50)
    var requestedMajorClubName: String? = null

    @field:Column(name = "major_club_deleted", nullable = false)
    var majorClubDeleted: Boolean = false

    @field:Column(name = "change_autonomous_club", nullable = false)
    var changeAutonomousClub: Boolean = false

    @field:Column(name = "original_autonomous_club_id")
    var originalAutonomousClubId: Long? = null

    @field:Column(name = "original_autonomous_club_name", length = 50)
    var originalAutonomousClubName: String? = null

    @field:Column(name = "requested_autonomous_club_id")
    var requestedAutonomousClubId: Long? = null

    @field:Column(name = "requested_autonomous_club_name", length = 50)
    var requestedAutonomousClubName: String? = null

    @field:Column(name = "autonomous_club_deleted", nullable = false)
    var autonomousClubDeleted: Boolean = false

    @field:Enumerated(EnumType.STRING)
    @field:Column(name = "request_status", nullable = false)
    var requestStatus: StudentEditStatus = StudentEditStatus.PENDING

    @field:Column(name = "requested_at", nullable = false, updatable = false)
    val requestedAt: LocalDateTime = LocalDateTime.now()

    @field:Column(name = "processed_at")
    var processedAt: LocalDateTime? = null

    @field:Column(name = "reject_reason", length = 500)
    var rejectReason: String? = null

    fun fields(): List<StudentEditField> =
        buildList {
            if (requestedRoomNumber != null) add(StudentEditField.DORMITORY_ROOM_NUMBER)
            if (changeMajorClub) add(StudentEditField.MAJOR_CLUB)
            if (changeAutonomousClub) add(StudentEditField.AUTONOMOUS_CLUB)
        }
}
