package team.themoment.datagsm.common.domain.project.repository

import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import team.themoment.datagsm.common.domain.project.entity.ProjectJpaEntity
import team.themoment.datagsm.common.domain.project.repository.custom.ProjectJpaCustomRepository

interface ProjectJpaRepository :
    JpaRepository<ProjectJpaEntity, Long>,
    ProjectJpaCustomRepository {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select project from ProjectJpaEntity project where project.id = :projectId")
    fun findByIdForUpdate(
        @Param("projectId") projectId: Long,
    ): ProjectJpaEntity?

    fun existsByName(projectName: String): Boolean

    fun existsByNameAndIdNot(
        projectName: String,
        projectId: Long,
    ): Boolean

    @Query("SELECT DISTINCT r FROM ProjectJpaEntity p JOIN p.repositories r")
    fun findAllRepositoryUrls(): List<String>
}
