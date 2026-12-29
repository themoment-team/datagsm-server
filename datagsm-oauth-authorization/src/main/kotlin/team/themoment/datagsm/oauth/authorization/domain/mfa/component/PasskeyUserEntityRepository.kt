package team.themoment.datagsm.oauth.authorization.domain.mfa.component

import org.springframework.data.repository.findByIdOrNull
import org.springframework.security.web.webauthn.api.Bytes
import org.springframework.security.web.webauthn.api.ImmutablePublicKeyCredentialUserEntity
import org.springframework.security.web.webauthn.api.PublicKeyCredentialUserEntity
import org.springframework.security.web.webauthn.management.PublicKeyCredentialUserEntityRepository
import org.springframework.stereotype.Component
import team.themoment.datagsm.common.domain.account.entity.AccountJpaEntity
import team.themoment.datagsm.common.domain.account.repository.AccountJpaRepository
import java.nio.ByteBuffer

/**
 * WebAuthn 사용자를 계정에서 바로 만든다. user handle로 계정 ID를 쓰므로 별도 테이블이 없다.
 */
@Component
class PasskeyUserEntityRepository(
    private val accountJpaRepository: AccountJpaRepository,
) : PublicKeyCredentialUserEntityRepository {
    override fun findById(id: Bytes): PublicKeyCredentialUserEntity? =
        accountJpaRepository.findByIdOrNull(toAccountId(id))?.let(::toUserEntity)

    override fun findByUsername(username: String): PublicKeyCredentialUserEntity? =
        accountJpaRepository.findByEmail(username).map(::toUserEntity).orElse(null)

    override fun save(userEntity: PublicKeyCredentialUserEntity): Unit = throw UnsupportedOperationException()

    override fun delete(id: Bytes): Unit = throw UnsupportedOperationException()

    companion object {
        fun toUserEntity(account: AccountJpaEntity): PublicKeyCredentialUserEntity =
            ImmutablePublicKeyCredentialUserEntity
                .builder()
                .id(toUserHandle(requireNotNull(account.id)))
                .name(account.email)
                .displayName(account.email)
                .build()

        fun toUserHandle(accountId: Long): Bytes = Bytes(ByteBuffer.allocate(Long.SIZE_BYTES).putLong(accountId).array())

        fun toAccountId(userHandle: Bytes): Long = ByteBuffer.wrap(userHandle.bytes).long
    }
}
