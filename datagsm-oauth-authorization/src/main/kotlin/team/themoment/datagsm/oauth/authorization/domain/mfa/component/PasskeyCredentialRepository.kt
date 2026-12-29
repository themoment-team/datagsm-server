package team.themoment.datagsm.oauth.authorization.domain.mfa.component

import org.springframework.security.web.webauthn.api.AuthenticatorTransport
import org.springframework.security.web.webauthn.api.Bytes
import org.springframework.security.web.webauthn.api.CredentialRecord
import org.springframework.security.web.webauthn.api.ImmutableCredentialRecord
import org.springframework.security.web.webauthn.api.ImmutablePublicKeyCose
import org.springframework.security.web.webauthn.management.UserCredentialRepository
import org.springframework.stereotype.Component
import team.themoment.datagsm.common.domain.mfa.entity.PasskeyJpaEntity
import team.themoment.datagsm.common.domain.mfa.repository.PasskeyJpaRepository
import java.time.LocalDateTime

@Component
class PasskeyCredentialRepository(
    private val passkeyJpaRepository: PasskeyJpaRepository,
) : UserCredentialRepository {
    override fun findByCredentialId(credentialId: Bytes): CredentialRecord? =
        passkeyJpaRepository.findByCredentialId(credentialId.bytes).map(::toRecord).orElse(null)

    override fun findByUserId(userId: Bytes): List<CredentialRecord> =
        passkeyJpaRepository.findAllByAccountId(PasskeyUserEntityRepository.toAccountId(userId)).map(::toRecord)

    // Spring Security는 등록할 때 새 기록을, 인증에 성공할 때 갱신된 기록을 이 메서드로 넘긴다.
    override fun save(credentialRecord: CredentialRecord) {
        val passkey =
            passkeyJpaRepository
                .findByCredentialId(credentialRecord.credentialId.bytes)
                .map { it.apply { lastUsedAt = LocalDateTime.now() } }
                .orElseGet { toEntity(credentialRecord) }
        passkey.signatureCount = credentialRecord.signatureCount
        passkey.uvInitialized = credentialRecord.isUvInitialized
        passkey.backupState = credentialRecord.isBackupState
        passkeyJpaRepository.save(passkey)
    }

    override fun delete(credentialId: Bytes): Unit = throw UnsupportedOperationException()

    private fun toEntity(record: CredentialRecord): PasskeyJpaEntity =
        PasskeyJpaEntity().apply {
            accountId = PasskeyUserEntityRepository.toAccountId(record.userEntityUserId)
            credentialId = record.credentialId.bytes
            publicKey = record.publicKey.bytes
            attestationObject = requireNotNull(record.attestationObject).bytes
            backupEligible = record.isBackupEligible
            transports = record.transports.map { it.value }.toSet()
            label = record.label
        }

    private fun toRecord(passkey: PasskeyJpaEntity): CredentialRecord =
        ImmutableCredentialRecord
            .builder()
            .credentialId(Bytes(passkey.credentialId))
            .userEntityUserId(PasskeyUserEntityRepository.toUserHandle(passkey.accountId))
            .publicKey(ImmutablePublicKeyCose(passkey.publicKey))
            .attestationObject(Bytes(passkey.attestationObject))
            .signatureCount(passkey.signatureCount)
            .uvInitialized(passkey.uvInitialized)
            .backupEligible(passkey.backupEligible)
            .backupState(passkey.backupState)
            .transports(passkey.transports.map(AuthenticatorTransport::valueOf).toSet())
            .label(passkey.label)
            .build()
}
