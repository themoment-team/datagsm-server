package team.themoment.datagsm.common.domain.mfa

import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import org.springframework.data.redis.core.convert.MappingRedisConverter
import org.springframework.data.redis.core.convert.RedisData
import org.springframework.data.redis.core.mapping.RedisMappingContext
import team.themoment.datagsm.common.domain.mfa.entity.MfaLoginRedisEntity
import team.themoment.datagsm.common.domain.oauth.dto.internal.StudentDataEditInput
import team.themoment.datagsm.common.domain.oauth.entity.IdpSessionHandoffRedisEntity
import team.themoment.datagsm.common.domain.oauth.entity.OauthAuthorizeStateRedisEntity

class MfaLoginRedisEntityMappingTest :
    DescribeSpec({
        val converter = MappingRedisConverter(RedisMappingContext()).apply { afterPropertiesSet() }

        fun <T : Any> roundTrip(
            entity: T,
            type: Class<T>,
            droppedField: String? = null,
        ): T {
            val data = RedisData()
            converter.write(entity, data)
            droppedField?.let { data.bucket.remove(it) }
            return converter.read(type, data).shouldNotBeNull()
        }

        describe("로그인 추가 인증에 쓰는 Redis 엔티티는") {
            context("학생 정보 입력값을 저장했다가 읽을 때") {
                it("입력값이 있든 없든 그대로 복원되어야 한다") {
                    listOf(
                        StudentDataEditInput(),
                        StudentDataEditInput(2, 1, 5, 301, 0L, 3L),
                    ).forEach { studentData ->
                        val login = MfaLoginRedisEntity("token", "user@gsm.hs.kr", "state", studentData, 600)

                        roundTrip(login, MfaLoginRedisEntity::class.java) shouldBe login
                    }
                }
            }

            context("새 필드가 생기기 전에 저장된 데이터를 읽을 때") {
                it("신뢰하지 않는 기기로 복원되어야 한다") {
                    val handoff = IdpSessionHandoffRedisEntity("ticket", "hash", "session", "client", "https://sp", ttl = 60)
                    val state = OauthAuthorizeStateRedisEntity("token", "client", "https://sp", null, null, null, setOf("a:b"))

                    roundTrip(handoff.copy(trustDevice = true), handoff.javaClass, "trustDevice") shouldBe handoff
                    roundTrip(state, state.javaClass) shouldBe state
                }
            }
        }
    })
