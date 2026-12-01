package team.themoment.datagsm.web.global.thirdparty.github

import java.io.ByteArrayOutputStream
import java.security.KeyFactory
import java.security.PrivateKey
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64

/**
 * GitHub App이 발급하는 private key(PKCS#1, `BEGIN RSA PRIVATE KEY`)와 PKCS#8(`BEGIN PRIVATE KEY`)을 모두 읽는다.
 * JDK는 PKCS#8만 읽으므로 PKCS#1은 rsaEncryption 알고리즘 식별자로 감싸 변환한다.
 */
object GithubPrivateKeyReader {
    private const val PKCS1_LABEL = "RSA PRIVATE KEY"
    private const val PKCS8_LABEL = "PRIVATE KEY"
    private val PEM_PATTERN = Regex("-----BEGIN ([A-Z ]+)-----(.+?)-----END \\1-----", RegexOption.DOT_MATCHES_ALL)

    // SEQUENCE { INTEGER 0, SEQUENCE { OID rsaEncryption, NULL } }의 앞부분
    private val PKCS8_VERSION_AND_ALGORITHM =
        byteArrayOf(
            0x02,
            0x01,
            0x00,
            0x30,
            0x0D,
            0x06,
            0x09,
            0x2A,
            0x86.toByte(),
            0x48,
            0x86.toByte(),
            0xF7.toByte(),
            0x0D,
            0x01,
            0x01,
            0x01,
            0x05,
            0x00,
        )

    fun read(pem: String): PrivateKey {
        val normalized = pem.replace("\\n", "\n").trim()
        val match = PEM_PATTERN.find(normalized) ?: throw IllegalArgumentException("Private key must be PEM encoded")
        val der = Base64.getMimeDecoder().decode(match.groupValues[2].trim())
        val pkcs8 =
            when (match.groupValues[1]) {
                PKCS1_LABEL -> wrapPkcs1(der)
                PKCS8_LABEL -> der
                else -> throw IllegalArgumentException("Unsupported private key type")
            }
        return KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(pkcs8))
    }

    private fun wrapPkcs1(pkcs1: ByteArray): ByteArray {
        val privateKeyOctets = derElement(0x04, pkcs1)
        return derElement(0x30, PKCS8_VERSION_AND_ALGORITHM + privateKeyOctets)
    }

    private fun derElement(
        tag: Int,
        content: ByteArray,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(tag)
        out.write(derLength(content.size))
        out.write(content)
        return out.toByteArray()
    }

    private fun derLength(length: Int): ByteArray {
        if (length < 0x80) return byteArrayOf(length.toByte())
        val bytes =
            generateSequence(length) { it ushr 8 }
                .takeWhile { it > 0 }
                .map { it.toByte() }
                .toList()
                .reversed()
        return byteArrayOf((0x80 or bytes.size).toByte()) + bytes.toByteArray()
    }
}
