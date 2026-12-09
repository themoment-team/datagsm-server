package team.themoment.datagsm.common.domain.project.entity

import jakarta.persistence.CollectionTable
import jakarta.persistence.Column
import jakarta.persistence.ElementCollection
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.JoinTable
import jakarta.persistence.ManyToMany
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import org.hibernate.annotations.DynamicUpdate
import team.themoment.datagsm.common.domain.club.entity.ClubJpaEntity
import team.themoment.datagsm.common.domain.project.entity.constant.ProjectCategory
import team.themoment.datagsm.common.domain.project.entity.constant.ProjectStatus
import team.themoment.datagsm.common.domain.student.entity.StudentJpaEntity

@Table(name = "tb_project")
@Entity
@DynamicUpdate
class ProjectJpaEntity {
    @field:Id
    @field:GeneratedValue(strategy = GenerationType.IDENTITY)
    @field:Column(name = "id")
    var id: Long? = null

    @field:Column(name = "name", nullable = false, length = 100)
    lateinit var name: String

    @field:Column(name = "description", nullable = false, length = 500, columnDefinition = "TEXT")
    lateinit var description: String

    @field:Column(name = "start_year", nullable = false)
    var startYear: Int = 0

    @field:Column(name = "end_year", nullable = true)
    var endYear: Int? = null

    @field:Column(name = "status", nullable = false)
    @field:Enumerated(EnumType.STRING)
    lateinit var status: ProjectStatus

    @field:Column(name = "icon_key", nullable = true, length = 300)
    var iconKey: String? = null

    @field:Column(name = "deployment_url", nullable = true, length = 300)
    var deploymentUrl: String? = null

    @field:ManyToOne(optional = true)
    @field:JoinColumn(name = "club_id", nullable = true, referencedColumnName = "id")
    var club: ClubJpaEntity? = null

    @field:ManyToOne(optional = true)
    @field:JoinColumn(name = "applied_by_id", nullable = true, referencedColumnName = "id")
    var appliedBy: StudentJpaEntity? = null

    @field:Column(name = "delegated_deletion_requester_id")
    var delegatedDeletionRequesterId: Long? = null

    @field:ManyToMany
    @field:JoinTable(
        name = "tb_project_participant",
        joinColumns = [JoinColumn(name = "project_id")],
        inverseJoinColumns = [JoinColumn(name = "student_id")],
    )
    var participants: MutableSet<StudentJpaEntity> = mutableSetOf()
        set(value) {
            field = value
            val delegatedId = delegatedDeletionRequesterId
            if (delegatedId != null && value.none { it.id == delegatedId }) {
                delegatedDeletionRequesterId = null
            }
        }

    @field:ElementCollection(fetch = FetchType.LAZY)
    @field:CollectionTable(name = "tb_project_category", joinColumns = [JoinColumn(name = "project_id")])
    @field:Column(name = "category", nullable = false)
    @field:Enumerated(EnumType.STRING)
    var categories: MutableSet<ProjectCategory> = mutableSetOf()

    @field:ElementCollection(fetch = FetchType.LAZY)
    @field:CollectionTable(name = "tb_project_repository", joinColumns = [JoinColumn(name = "project_id")])
    @field:Column(name = "repository_url", nullable = false, length = 300)
    var repositories: MutableSet<String> = mutableSetOf()

    @field:ElementCollection(fetch = FetchType.LAZY)
    @field:CollectionTable(name = "tb_project_tech_stack", joinColumns = [JoinColumn(name = "project_id")])
    @field:Column(name = "tech_stack_name", nullable = false, length = 50)
    var techStacks: MutableSet<String> = mutableSetOf()

    val deletionRequestHolderId: Long?
        get() = delegatedDeletionRequesterId?.takeIf { id -> participants.any { it.id == id } } ?: appliedBy?.id
}
