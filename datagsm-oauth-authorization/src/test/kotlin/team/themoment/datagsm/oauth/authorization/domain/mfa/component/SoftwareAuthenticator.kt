package team.themoment.datagsm.oauth.authorization.domain.mfa.component

import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.nio.ByteBuffer
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.util.Base64

/**
 * 브라우저와 지문 인식기 대신 실제 ES256 서명으로 WebAuthn 응답을 만드는 테스트용 인증기.
 */
class SoftwareAuthenticator(
    private val rpId: String,
    private val origin: String,
    private val countsSignatures: Boolean = true,
) {
    private val credentialId = ByteArray(16).also { java.security.SecureRandom().nextBytes(it) }
    private val keyPair =
        KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
    private var signCount = 0

    fun create(
        challenge: String,
        userVerified: Boolean = true,
    ): Map<String, Any?> {
        val attestedCredentialData =
            ByteArray(16) + ByteBuffer.allocate(2).putShort(credentialId.size.toShort()).array() + credentialId + coseKey()
        val authData = authenticatorData(ATTESTED_DATA_FLAG, userVerified) + attestedCredentialData
        val attestationObject =
            byteArrayOf(0xa3.toByte()) + text("fmt") + text("none") + text("attStmt") + 0xa0.toByte() +
                text("authData") + byteArrayOf(0x58, authData.size.toByte()) + authData
        return credential(
            mapOf(
                "clientDataJSON" to encode(clientData("webauthn.create", challenge)),
                "attestationObject" to encode(attestationObject),
                "transports" to listOf("internal", "future-transport"),
            ),
        )
    }

    fun get(
        challenge: String,
        userVerified: Boolean = true,
    ): Map<String, Any?> {
        val clientData = clientData("webauthn.get", challenge)
        val authData = authenticatorData(0, userVerified)
        val signature =
            Signature.getInstance("SHA256withECDSA").run {
                initSign(keyPair.private)
                update(authData + sha256(clientData))
                sign()
            }
        return credential(
            mapOf(
                "clientDataJSON" to encode(clientData),
                "authenticatorData" to encode(authData),
                "signature" to encode(signature),
            ),
        )
    }

    private fun credential(response: Map<String, Any?>): Map<String, Any?> =
        mapOf(
            "id" to encode(credentialId),
            "rawId" to encode(credentialId),
            "type" to "public-key",
            "response" to response,
            "clientExtensionResults" to emptyMap<String, Any?>(),
        )

    private fun clientData(
        type: String,
        challenge: String,
    ): ByteArray = """{"type":"$type","challenge":"$challenge","origin":"$origin","crossOrigin":false}""".toByteArray()

    private fun authenticatorData(
        flags: Int,
        userVerified: Boolean,
    ): ByteArray =
        ByteBuffer
            .allocate(37)
            .put(sha256(rpId.toByteArray()))
            .put((flags or USER_PRESENT_FLAG or if (userVerified) USER_VERIFIED_FLAG else 0).toByte())
            .putInt(if (countsSignatures) ++signCount else 0)
            .array()

    // COSE EC2 키: {1: 2, 3: -7, -1: 1, -2: x, -3: y}
    private fun coseKey(): ByteArray {
        val point = (keyPair.public as ECPublicKey).w
        return ByteArrayOutputStream()
            .apply {
                write(byteArrayOf(0xa5.toByte(), 0x01, 0x02, 0x03, 0x26, 0x20, 0x01, 0x21, 0x58, 0x20))
                write(fixed32(point.affineX))
                write(byteArrayOf(0x22, 0x58, 0x20))
                write(fixed32(point.affineY))
            }.toByteArray()
    }

    private fun fixed32(value: BigInteger): ByteArray =
        value
            .toByteArray()
            .takeLast(32)
            .toByteArray()
            .let { ByteArray(32 - it.size) + it }

    private fun text(value: String): ByteArray = byteArrayOf((0x60 + value.length).toByte()) + value.toByteArray()

    private fun sha256(value: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(value)

    private fun encode(value: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(value)

    companion object {
        private const val USER_PRESENT_FLAG = 0x01
        private const val USER_VERIFIED_FLAG = 0x04
        private const val ATTESTED_DATA_FLAG = 0x40
    }
}
