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
    name = "tb_server_health_check",
    indexes = [Index(name = "idx_server_health_check_checked_at", columnList = "checked_at")],
)
@Entity
class ServerHealthCheckJpaEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    var id: Long? = null

    @Enumerated(EnumType.STRING)
    @Column(name = "server_type", nullable = false, length = 32)
    lateinit var serverType: ServerType

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    lateinit var status: ServerStatus

    @Column(name = "response_time_ms")
    var responseTimeMs: Long? = null

    @Column(name = "checked_at", nullable = false)
    lateinit var checkedAt: LocalDateTime
}
