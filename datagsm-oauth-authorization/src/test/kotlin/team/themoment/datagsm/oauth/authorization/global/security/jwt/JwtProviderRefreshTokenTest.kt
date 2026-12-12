package team.themoment.datagsm.oauth.authorization.global.security.jwt

import io.jsonwebtoken.Jwts
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import team.themoment.datagsm.oauth.authorization.global.data.OauthJwtProvisionEnvironment
import java.security.KeyPairGenerator
import java.util.Base64
import java.util.Date

class JwtProviderRefreshTokenTest :
    DescribeSpec({

        val keyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val encoder = Base64.getMimeEncoder()
        val jwtEnvironment =
            mockk<OauthJwtProvisionEnvironment> {
                every { privateKey } returns encoder.encodeToString(keyPair.private.encoded)
                every { publicKey } returns encoder.encodeToString(keyPair.public.encoded)
                every { keyId } returns "test-key-id"
                every { refreshTokenExpiration } returns 2592000000L
                every { accessTokenExpiration } returns 3600000L
            }
        val jwtProvider = JwtProvider(jwtEnvironment, mockk())

        describe("JwtProvider 클래스의") {
            describe("getFamilyIdFromToken 메서드는") {

                context("generateOauthRefreshToken으로 발급한 토큰일 때") {
                    it("발급할 때 넣은 familyId를 반환한다") {
                        val token = jwtProvider.generateOauthRefreshToken("user@gsm.hs.kr", "client-1", "family-1")

                        jwtProvider.getFamilyIdFromToken(token) shouldBe "family-1"
                    }
                }

                context("familyId 클레임이 없는 토큰일 때") {
                    it("null을 반환한다") {
                        val token =
                            Jwts
                                .builder()
                                .subject("user@gsm.hs.kr")
                                .claim("clientId", "client-1")
                                .expiration(Date(System.currentTimeMillis() + 60_000))
                                .signWith(keyPair.private, Jwts.SIG.RS256)
                                .compact()

                        jwtProvider.getFamilyIdFromToken(token) shouldBe null
                    }
                }
            }

            describe("isAccessToken 메서드는") {
                it("scopes 클레임이 있는 client_credentials access token이면 true를 반환한다") {
                    val token = jwtProvider.generateClientCredentialsAccessToken("client-1", emptySet())

                    jwtProvider.isAccessToken(token) shouldBe true
                }

                it("refresh token이면 false를 반환한다") {
                    val token = jwtProvider.generateOauthRefreshToken("user@gsm.hs.kr", "client-1", "family-1")

                    jwtProvider.isAccessToken(token) shouldBe false
                }

                it("familyId 도입 전에 발급된 refresh token이면 false를 반환한다") {
                    val token =
                        Jwts
                            .builder()
                            .subject("user@gsm.hs.kr")
                            .claim("clientId", "client-1")
                            .expiration(Date(System.currentTimeMillis() + 60_000))
                            .signWith(keyPair.private, Jwts.SIG.RS256)
                            .compact()

                    jwtProvider.isAccessToken(token) shouldBe false
                }
            }
        }
    })
