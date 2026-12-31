package team.themoment.datagsm.common.domain.student.repository

import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import team.themoment.datagsm.common.domain.student.entity.StudentEditRequestJpaEntity
import team.themoment.datagsm.common.domain.student.repository.custom.StudentEditRequestJpaCustomRepository

interface StudentEditRequestJpaRepository :
    JpaRepository<StudentEditRequestJpaEntity, Long>,
    StudentEditRequestJpaCustomRepository {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from StudentEditRequestJpaEntity r where r.id = :id")
    fun findByIdForUpdate(
        @Param("id") id: Long,
    ): StudentEditRequestJpaEntity?
}
