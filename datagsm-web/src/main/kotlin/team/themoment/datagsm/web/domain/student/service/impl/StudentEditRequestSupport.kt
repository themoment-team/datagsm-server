package team.themoment.datagsm.web.domain.student.service.impl

import org.springframework.http.HttpStatus
import team.themoment.datagsm.common.domain.club.entity.ClubJpaEntity
import team.themoment.datagsm.common.domain.club.entity.constant.ClubStatus
import team.themoment.datagsm.common.domain.club.entity.constant.ClubType
import team.themoment.datagsm.common.domain.club.repository.ClubJpaRepository
import team.themoment.datagsm.common.domain.student.entity.StudentEditRequestJpaEntity
import team.themoment.datagsm.common.domain.student.entity.StudentJpaEntity
import team.themoment.datagsm.common.domain.student.entity.constant.StudentEditStatus
import team.themoment.datagsm.common.domain.student.entity.constant.StudentRole
import team.themoment.datagsm.common.domain.student.repository.StudentEditRequestJpaRepository
import team.themoment.sdk.exception.ExpectedException

internal fun StudentEditRequestJpaRepository.pendingRequest(requestId: Long): StudentEditRequestJpaEntity {
    val request = findByIdForUpdate(requestId) ?: throw notFound()
    if (request.requestStatus != StudentEditStatus.PENDING) {
        throw ExpectedException("이미 처리된 신청입니다.", HttpStatus.CONFLICT)
    }
    return request
}

internal fun notFound() = ExpectedException("신청 내역을 찾을 수 없습니다.", HttpStatus.NOT_FOUND)

internal fun validateStudent(student: StudentJpaEntity) {
    if (student.role == StudentRole.GRADUATE || student.role == StudentRole.WITHDRAWN) {
        throw ExpectedException("재학생만 정보를 변경할 수 있습니다.", HttpStatus.BAD_REQUEST)
    }
}

internal fun ClubJpaRepository.findClubs(
    majorId: Long?,
    autonomousId: Long?,
): RequestedClubs {
    val ids = listOfNotNull(majorId, autonomousId)
    val clubs = if (ids.isEmpty()) emptyMap() else findAllById(ids).associateBy { it.id }
    val major = clubs[majorId]?.takeIf { it.status == ClubStatus.ACTIVE }
    val autonomous = clubs[autonomousId]?.takeIf { it.status == ClubStatus.ACTIVE }
    return RequestedClubs(
        major = major,
        autonomous = autonomous,
        majorDeleted = majorId != null && major == null,
        autonomousDeleted = autonomousId != null && autonomous == null,
    )
}

internal class RequestedClubs(
    val major: ClubJpaEntity?,
    val autonomous: ClubJpaEntity?,
    val majorDeleted: Boolean,
    val autonomousDeleted: Boolean,
) {
    fun unavailable(): Boolean =
        majorDeleted ||
            autonomousDeleted ||
            (major != null && major.type != ClubType.MAJOR_CLUB) ||
            (autonomous != null && autonomous.type != ClubType.AUTONOMOUS_CLUB)
}
