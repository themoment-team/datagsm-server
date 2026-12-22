package team.themoment.datagsm.web.domain.student.support

import org.springframework.stereotype.Component
import team.themoment.datagsm.common.domain.club.repository.ClubJpaRepository
import team.themoment.datagsm.common.domain.student.entity.StudentJpaEntity
import team.themoment.datagsm.common.domain.student.entity.constant.StudentRole

/**
 * 졸업·자퇴로 학적이 끝난 학생의 재학 정보와 동아리 부장직을 정리한다.
 * 호출하는 서비스의 쓰기 트랜잭션 안에서 실행되어야 변경이 반영된다.
 */
@Component
class StudentEnrollmentTerminator(
    private val clubJpaRepository: ClubJpaRepository,
) {
    fun terminate(
        students: List<StudentJpaEntity>,
        role: StudentRole,
    ) {
        if (students.isEmpty()) return

        clubJpaRepository.findAllByLeaderIn(students).forEach { it.leader = null }
        students.forEach { student ->
            student.role = role
            student.major = null
            student.specialty = null
            student.studentNumber = null
            student.dormitoryRoomNumber = null
            student.majorClub = null
            student.autonomousClub = null
        }
    }
}
