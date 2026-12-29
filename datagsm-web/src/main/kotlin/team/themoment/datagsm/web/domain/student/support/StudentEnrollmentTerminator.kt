package team.themoment.datagsm.web.domain.student.support

import org.springframework.context.ApplicationEventPublisher
import org.springframework.stereotype.Component
import team.themoment.datagsm.common.domain.club.entity.ClubJpaEntity
import team.themoment.datagsm.common.domain.club.repository.ClubJpaRepository
import team.themoment.datagsm.common.domain.event.dto.internal.EventDispatchRequested
import team.themoment.datagsm.common.domain.event.dto.payload.ClubEventObject
import team.themoment.datagsm.common.domain.event.dto.payload.EventChangeItem
import team.themoment.datagsm.common.domain.event.dto.payload.EventChangedData
import team.themoment.datagsm.common.domain.event.dto.payload.EventStudentRef
import team.themoment.datagsm.common.domain.event.entity.constant.EventType
import team.themoment.datagsm.common.domain.student.entity.StudentJpaEntity
import team.themoment.datagsm.common.domain.student.entity.constant.StudentRole
import team.themoment.datagsm.common.domain.student.repository.StudentDataEditRequestJpaRepository
import team.themoment.datagsm.common.domain.student.repository.StudentJpaRepository

/**
 * 졸업·자퇴로 학적이 끝난 학생의 재학 정보와 동아리 부장직, 처리되지 않은 정보 수정 요청을 정리한다.
 * 부장직이 해제된 동아리는 CLUB_UPDATED로 알리고, 부원만 빠진 동아리는 STUDENT_UPDATED로 알 수 있어 발행하지 않는다.
 * STUDENT_UPDATED는 호출하는 서비스가 발행하며, 그 서비스의 쓰기 트랜잭션 안에서 실행되어야 한다.
 */
@Component
class StudentEnrollmentTerminator(
    private val studentJpaRepository: StudentJpaRepository,
    private val studentDataEditRequestJpaRepository: StudentDataEditRequestJpaRepository,
    private val clubJpaRepository: ClubJpaRepository,
    private val applicationEventPublisher: ApplicationEventPublisher,
) {
    fun terminate(
        students: List<StudentJpaEntity>,
        role: StudentRole,
    ) {
        if (students.isEmpty()) return

        val ledClubs = clubJpaRepository.findAllByLeaderIn(students)
        val membersByClubId = findMembersByClubId(ledClubs)
        val olds =
            ledClubs.mapIndexed { index, club ->
                EventChangeItem(index, generateClubEventObject(club, membersByClubId[club.id].orEmpty()))
            }

        ledClubs.forEach { it.leader = null }
        students.forEach { student ->
            student.role = role
            student.major = null
            student.specialty = null
            student.studentNumber = null
            student.dormitoryRoomNumber = null
            student.majorClub = null
            student.autonomousClub = null
        }
        // 요청이 남아 있으면 로그인할 때 학번·호실·동아리를 다시 입력받아 저장하므로 함께 삭제한다.
        studentDataEditRequestJpaRepository.deleteAll(
            studentDataEditRequestJpaRepository.findAllByStudentIdIn(students.mapNotNull { it.id }),
        )

        if (ledClubs.isEmpty()) return

        val terminatedIds = students.map { it.id }.toSet()
        val news =
            ledClubs.mapIndexed { index, club ->
                val remainingMembers = membersByClubId[club.id].orEmpty().filter { it.id !in terminatedIds }
                EventChangeItem(index, generateClubEventObject(club, remainingMembers))
            }
        applicationEventPublisher.publishEvent(
            EventDispatchRequested(
                EventType.CLUB_UPDATED,
                EventChangedData(old = olds, new = news),
            ),
        )
    }

    private fun findMembersByClubId(clubs: List<ClubJpaEntity>): Map<Long?, List<StudentJpaEntity>> {
        if (clubs.isEmpty()) return emptyMap()

        val majorClubMembers = studentJpaRepository.findByMajorClubIn(clubs).map { it.majorClub?.id to it }
        val autonomousClubMembers = studentJpaRepository.findByAutonomousClubIn(clubs).map { it.autonomousClub?.id to it }
        return (majorClubMembers + autonomousClubMembers).groupBy({ it.first }, { it.second })
    }

    private fun generateClubEventObject(
        club: ClubJpaEntity,
        members: List<StudentJpaEntity>,
    ): ClubEventObject =
        ClubEventObject(
            clubId = club.id!!,
            name = club.name,
            type = club.type.name,
            foundedYear = club.foundedYear,
            status = club.status.name,
            abolishedYear = club.abolishedYear,
            leader = club.leader?.let { EventStudentRef(it.studentNumber?.fullStudentNumber, it.name) },
            participants =
                members
                    .filter { it.id != club.leader?.id }
                    .map { EventStudentRef(it.studentNumber?.fullStudentNumber, it.name) },
        )
}
