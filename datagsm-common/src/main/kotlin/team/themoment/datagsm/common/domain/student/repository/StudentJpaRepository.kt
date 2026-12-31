package team.themoment.datagsm.common.domain.student.repository

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import team.themoment.datagsm.common.domain.club.entity.ClubJpaEntity
import team.themoment.datagsm.common.domain.student.dto.internal.ParticipantInfoDto
import team.themoment.datagsm.common.domain.student.entity.StudentJpaEntity
import team.themoment.datagsm.common.domain.student.repository.custom.StudentJpaCustomRepository
import java.util.Optional

interface StudentJpaRepository :
    JpaRepository<StudentJpaEntity, Long>,
    StudentJpaCustomRepository {
    fun findByEmail(email: String): Optional<StudentJpaEntity>

    fun findByMajorClub(club: ClubJpaEntity): List<StudentJpaEntity>

    fun findByAutonomousClub(club: ClubJpaEntity): List<StudentJpaEntity>

    fun findByMajorClubIn(clubs: List<ClubJpaEntity>): List<StudentJpaEntity>

    fun findByAutonomousClubIn(clubs: List<ClubJpaEntity>): List<StudentJpaEntity>

    fun findByStudentNumberStudentGradeAndStudentNumberStudentClassAndStudentNumberStudentNumberAndName(
        grade: Int,
        classNum: Int,
        number: Int,
        name: String,
    ): StudentJpaEntity?

    /** 엔티티로 조회하면 즉시 로딩되는 동아리마다 쿼리가 추가되므로 필요한 컬럼만 조회한다 */
    @Query(
        """
        select new team.themoment.datagsm.common.domain.student.dto.internal.ParticipantInfoDto(
            student.id,
            student.name,
            student.email,
            student.studentNumber.studentGrade * 1000
                + student.studentNumber.studentClass * 100
                + student.studentNumber.studentNumber,
            student.major,
            student.sex
        )
        from StudentJpaEntity student
        where student.id in :studentIds
        """,
    )
    fun findParticipantInfosByIdIn(
        @Param("studentIds") studentIds: Collection<Long>,
    ): List<ParticipantInfoDto>
}
