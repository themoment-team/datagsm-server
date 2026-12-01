package team.themoment.datagsm.web.global.thirdparty.github

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.interfaces.RSAPrivateCrtKey
import java.util.Base64

class GithubPrivateKeyReaderTest :
    DescribeSpec({

        val keyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val privateKey = keyPair.private as RSAPrivateCrtKey

        fun derLength(length: Int): ByteArray {
            if (length < 0x80) return byteArrayOf(length.toByte())
            val bytes = BigInteger.valueOf(length.toLong()).toByteArray().dropWhile { it == 0.toByte() }
            return byteArrayOf((0x80 or bytes.size).toByte()) + bytes.toByteArray()
        }

        fun der(
            tag: Int,
            content: ByteArray,
        ): ByteArray =
            ByteArrayOutputStream()
                .apply {
                    write(tag)
                    write(derLength(content.size))
                    write(content)
                }.toByteArray()

        // GitHub App이 내려주는 PKCS#1 RSAPrivateKey 구조를 직접 만든다
        fun pkcs1(key: RSAPrivateCrtKey): ByteArray {
            val integers =
                listOf(
                    BigInteger.ZERO,
                    key.modulus,
                    key.publicExponent,
                    key.privateExponent,
                    key.primeP,
                    key.primeQ,
                    key.primeExponentP,
                    key.primeExponentQ,
                    key.crtCoefficient,
                )
            return der(0x30, integers.map { der(0x02, it.toByteArray()) }.reduce { acc, bytes -> acc + bytes })
        }

        fun pem(
            label: String,
            der: ByteArray,
        ): String =
            "-----BEGIN $label-----\n" +
                Base64.getMimeEncoder(64, "\n".toByteArray()).encodeToString(der) +
                "\n-----END $label-----\n"

        fun signsLikeOriginal(read: java.security.PrivateKey): Boolean {
            val data = "datagsm".toByteArray()
            val signature =
                Signature.getInstance("SHA256withRSA").apply { initSign(read) }.run {
                    update(data)
                    sign()
                }
            return Signature.getInstance("SHA256withRSA").apply { initVerify(keyPair.public) }.run {
                update(data)
                verify(signature)
            }
        }

        describe("GithubPrivateKeyReader 클래스의") {
            describe("read 메서드는") {

                context("GitHub App이 발급한 PKCS#1 키면") {
                    it("서명에 쓸 수 있는 키로 읽어야 한다") {
                        val result = GithubPrivateKeyReader.read(pem("RSA PRIVATE KEY", pkcs1(privateKey)))

                        signsLikeOriginal(result) shouldBe true
                    }
                }

                context("PKCS#8 키면") {
                    it("그대로 읽어야 한다") {
                        val result = GithubPrivateKeyReader.read(pem("PRIVATE KEY", privateKey.encoded))

                        signsLikeOriginal(result) shouldBe true
                    }
                }

                context("환경 변수처럼 줄바꿈이 \\n 문자로 들어오면") {
                    it("줄바꿈을 복원해 읽어야 한다") {
                        val escaped = pem("RSA PRIVATE KEY", pkcs1(privateKey)).replace("\n", "\\n")

                        val result = GithubPrivateKeyReader.read(escaped)

                        signsLikeOriginal(result) shouldBe true
                    }
                }

                context("PEM 형식이 아니거나 지원하지 않는 키면") {
                    it("IllegalArgumentException을 던져야 한다") {
                        shouldThrow<IllegalArgumentException> { GithubPrivateKeyReader.read("not a key") }
                        shouldThrow<IllegalArgumentException> {
                            GithubPrivateKeyReader.read(pem("EC PRIVATE KEY", byteArrayOf(1, 2, 3)))
                        }
                    }
                }
            }
        }
    })
