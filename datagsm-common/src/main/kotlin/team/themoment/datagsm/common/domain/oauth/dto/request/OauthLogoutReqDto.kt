package team.themoment.datagsm.common.domain.oauth.dto.request

import com.fasterxml.jackson.annotation.JsonAlias
import com.fasterxml.jackson.annotation.JsonProperty
import io.swagger.v3.oas.annotations.media.Schema

data class OauthLogoutReqDto(
    @param:Schema(
        description = "로그아웃하는 앱이 가진 refresh token. 보내면 이 토큰이 속한 로그인 하나만 폐기하고, 같은 계정의 다른 기기·앱 로그인은 유지합니다.",
        nullable = true,
    )
    @field:JsonProperty("refresh_token")
    @field:JsonAlias("refreshToken")
    val refreshToken: String? = null,
)
