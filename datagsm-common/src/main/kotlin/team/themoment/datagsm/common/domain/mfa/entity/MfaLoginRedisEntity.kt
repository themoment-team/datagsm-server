package team.themoment.datagsm.common.domain.mfa.entity

import org.springframework.data.annotation.Id
import org.springframework.data.redis.core.RedisHash
import org.springframework.data.redis.core.TimeToLive
import org.springframework.data.redis.core.index.Indexed
import team.themoment.datagsm.common.domain.oauth.dto.internal.StudentDataEditInput

/**
 * 비밀번호는 맞았지만 추가 인증이 남은 로그인.
 *
 * 인가용 state 토큰은 비밀번호 확인 전에 만들어져 제3자가 알 수 있으므로, 비밀번호를 통과한 뒤 token을 새로 발급한다.
 * studentData를 여기 보관하는 것은 비밀번호만 아는 사람이 학생 정보를 바꾸지 못하도록 추가 인증 뒤에 반영하기 위해서다.
 */
@RedisHash("mfa_login")
data class MfaLoginRedisEntity(
    @Id
    val token: String,
    // 비밀번호를 바꾸면 이전 비밀번호로 시작한 로그인을 끊어야 하므로 역방향 조회가 필요하다.
    @Indexed
    val email: String,
    val stateToken: String,
    val studentData: StudentDataEditInput = StudentDataEditInput(),
    @TimeToLive
    val ttl: Long,
)
