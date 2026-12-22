package team.themoment.datagsm.common.domain.serverstatus.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Index
import jakarta.persistence.Table
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerStatus
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerType
import java.time.LocalDateTime

@Table(
    name = "tb_server_status_change",
    indexes = [
        Index(name = "idx_server_status_change_server_changed", columnList = "server_type, changed_at"),
        Index(name = "idx_server_status_change_changed_at", columnList = "changed_at"),
    ],
)
@Entity
class ServerStatusChangeJpaEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    var id: Long? = null

    @Enumerated(EnumType.STRING)
    @Column(name = "server_type", nullable = false, length = 32)
    lateinit var serverType: ServerType

    @Enumerated(EnumType.STRING)
    @Column(name = "previous_status", length = 16)
    var previousStatus: ServerStatus? = null

    @Enumerated(EnumType.STRING)
    @Column(name = "current_status", nullable = false, length = 16)
    lateinit var currentStatus: ServerStatus

    @Column(name = "changed_at", nullable = false)
    lateinit var changedAt: LocalDateTime
}
