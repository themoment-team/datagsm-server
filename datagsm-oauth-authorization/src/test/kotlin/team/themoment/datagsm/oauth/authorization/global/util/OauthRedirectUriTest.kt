package team.themoment.datagsm.oauth.authorization.global.util

import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe

class OauthRedirectUriTest :
    DescribeSpec({
        describe("OauthRedirectUri 클래스의") {
            describe("appendQuery 메서드는") {
                context("쿼리가 없는 주소일 때") {
                    it("'?'로 파라미터를 이어 붙여야 한다") {
                        val result = OauthRedirectUri.appendQuery("https://example.com/cb", "code" to "abc", "state" to "xyz")

                        result shouldBe "https://example.com/cb?code=abc&state=xyz"
                    }
                }

                context("이미 쿼리가 있는 주소일 때") {
                    it("'&'로 파라미터를 이어 붙여야 한다") {
                        val result = OauthRedirectUri.appendQuery("https://example.com/cb?app=1", "code" to "abc")

                        result shouldBe "https://example.com/cb?app=1&code=abc"
                    }
                }

                context("값이 null인 파라미터가 있을 때") {
                    it("그 파라미터는 붙이지 않아야 한다") {
                        val result = OauthRedirectUri.appendQuery("https://example.com/cb", "error" to "invalid_scope", "state" to null)

                        result shouldBe "https://example.com/cb?error=invalid_scope"
                    }
                }

                context("모든 값이 null일 때") {
                    it("주소를 그대로 반환해야 한다") {
                        val result = OauthRedirectUri.appendQuery("https://example.com/cb", "state" to null)

                        result shouldBe "https://example.com/cb"
                    }
                }

                context("값에 '&'나 '='가 들어 있을 때") {
                    it("인코딩되어 다른 파라미터를 만들지 못해야 한다") {
                        val result = OauthRedirectUri.appendQuery("https://example.com/cb", "state" to "a&code=evil")

                        result shouldBe "https://example.com/cb?state=a%26code%3Devil"
                    }
                }
            }

            describe("matchesRegistered 메서드는") {
                val registered = "https://example.com/cb"

                context("appendQuery로 만든 주소일 때") {
                    it("일치로 판정해야 한다") {
                        val redirectUrl = OauthRedirectUri.appendQuery(registered, "code" to "abc", "state" to "xyz")

                        OauthRedirectUri.matchesRegistered(redirectUrl, registered) shouldBe true
                    }
                }

                context("이미 쿼리가 있는 등록 주소에 appendQuery로 붙였을 때") {
                    it("일치로 판정해야 한다") {
                        val registeredWithQuery = "https://example.com/cb?app=1"
                        val redirectUrl = OauthRedirectUri.appendQuery(registeredWithQuery, "code" to "abc")

                        OauthRedirectUri.matchesRegistered(redirectUrl, registeredWithQuery) shouldBe true
                    }
                }

                context("등록 주소와 정확히 같을 때") {
                    it("일치로 판정해야 한다") {
                        OauthRedirectUri.matchesRegistered(registered, registered) shouldBe true
                    }
                }

                context("등록 주소를 접두사로 가진 다른 도메인일 때") {
                    it("일치하지 않는다고 판정해야 한다") {
                        OauthRedirectUri.matchesRegistered("https://example.com.attacker.io/cb?code=abc", "https://example.com") shouldBe
                            false
                    }
                }

                context("등록 주소 뒤에 경로가 이어질 때") {
                    it("일치하지 않는다고 판정해야 한다") {
                        OauthRedirectUri.matchesRegistered("https://example.com/cb/evil?code=abc", registered) shouldBe false
                    }
                }
            }
        }
    })
