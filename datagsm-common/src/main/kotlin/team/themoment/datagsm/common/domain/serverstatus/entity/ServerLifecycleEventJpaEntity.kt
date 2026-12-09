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
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerLifecycleEventType
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerType
import java.time.LocalDateTime

@Table(
    name = "tb_server_lifecycle_event",
    indexes = [
        Index(name = "idx_server_lifecycle_event_server_occurred", columnList = "server_type, occurred_at"),
        Index(name = "idx_server_lifecycle_event_occurred_at", columnList = "occurred_at"),
    ],
)
@Entity
class ServerLifecycleEventJpaEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    var id: Long? = null

    @Enumerated(EnumType.STRING)
    @Column(name = "server_type", nullable = false, length = 32)
    lateinit var serverType: ServerType

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false, length = 16)
    lateinit var eventType: ServerLifecycleEventType

    @Column(name = "occurred_at", nullable = false)
    lateinit var occurredAt: LocalDateTime
}
