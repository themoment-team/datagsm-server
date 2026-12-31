package team.themoment.datagsm.common.domain.mfa.entity

import jakarta.persistence.Column
import jakarta.persistence.Convert
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Index
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import org.hibernate.annotations.CreationTimestamp
import team.themoment.datagsm.common.global.converter.StringSetConverter
import java.time.LocalDateTime

@Table(
    name = "tb_passkey",
    uniqueConstraints = [UniqueConstraint(name = "uk_passkey_credential_id", columnNames = ["credential_id"])],
    indexes = [Index(name = "idx_passkey_account_id", columnList = "account_id")],
)
@Entity
class PasskeyJpaEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    var id: Long? = null

    @Column(name = "account_id", nullable = false, updatable = false)
    var accountId: Long = 0

    @Column(name = "credential_id", length = 1023, nullable = false, updatable = false)
    lateinit var credentialId: ByteArray

    @Column(name = "public_key", columnDefinition = "blob", nullable = false, updatable = false)
    lateinit var publicKey: ByteArray

    // Spring Security는 인증할 때 공개키를 publicKey가 아니라 이 값에서 다시 읽는다.
    @Column(name = "attestation_object", columnDefinition = "blob", nullable = false, updatable = false)
    lateinit var attestationObject: ByteArray

    @Column(name = "signature_count", nullable = false)
    var signatureCount: Long = 0

    @Column(name = "uv_initialized", nullable = false)
    var uvInitialized: Boolean = false

    @Column(name = "backup_eligible", nullable = false)
    var backupEligible: Boolean = false

    @Column(name = "backup_state", nullable = false)
    var backupState: Boolean = false

    @Convert(converter = StringSetConverter::class)
    @Column(name = "transports", nullable = false)
    var transports: Set<String> = emptySet()

    @Column(name = "label", length = 50, nullable = false)
    lateinit var label: String

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    var createdAt: LocalDateTime? = null

    @Column(name = "last_used_at")
    var lastUsedAt: LocalDateTime? = null
}
