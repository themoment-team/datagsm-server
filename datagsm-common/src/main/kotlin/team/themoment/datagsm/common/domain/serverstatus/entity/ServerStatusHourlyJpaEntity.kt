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
import jakarta.persistence.UniqueConstraint
import org.hibernate.annotations.DynamicUpdate
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerStatus
import team.themoment.datagsm.common.domain.serverstatus.entity.constant.ServerType
import java.time.LocalDateTime

@Table(
    name = "tb_server_status_hourly",
    uniqueConstraints = [
        UniqueConstraint(name = "uk_server_status_hourly_server_hour", columnNames = ["server_type", "hour_start"]),
    ],
    indexes = [Index(name = "idx_server_status_hourly_hour_start", columnList = "hour_start")],
)
@Entity
@DynamicUpdate
class ServerStatusHourlyJpaEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    var id: Long? = null

    @Enumerated(EnumType.STRING)
    @Column(name = "server_type", nullable = false, length = 32)
    lateinit var serverType: ServerType

    @Column(name = "hour_start", nullable = false)
    lateinit var hourStart: LocalDateTime

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    lateinit var status: ServerStatus

    @Column(name = "total_count", nullable = false)
    var totalCount: Int = 0

    @Column(name = "success_count", nullable = false)
    var successCount: Int = 0

    @Column(name = "avg_response_time_ms")
    var avgResponseTimeMs: Long? = null
}
