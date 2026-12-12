package team.themoment.datagsm.common.domain.oauth.dto.request

import com.fasterxml.jackson.annotation.JsonAlias
import com.fasterxml.jackson.annotation.JsonProperty
import io.swagger.v3.oas.annotations.media.Schema

data class Oauth2RevokeReqDto(
    @param:Schema(description = "폐기할 refresh token", requiredMode = Schema.RequiredMode.REQUIRED)
    @field:JsonProperty("token")
    val token: String? = null,
    @param:Schema(
        description = "토큰 종류 힌트. 받기만 하고 판단에는 쓰지 않습니다.",
        example = "refresh_token",
        nullable = true,
    )
    @field:JsonProperty("token_type_hint")
    @field:JsonAlias("tokenTypeHint")
    val tokenTypeHint: String? = null,
    @param:Schema(
        description = "클라이언트 ID. client_secret_basic 사용 시 헤더로 전달할 수 있습니다.",
        example = "client-123",
        nullable = true,
    )
    @field:JsonProperty("client_id")
    @field:JsonAlias("clientId")
    val clientId: String? = null,
    @param:Schema(
        description = "클라이언트 secret. client_secret_basic과 중복 전달할 수 없으며, refresh_token 갱신처럼 생략할 수 있습니다.",
        nullable = true,
    )
    @field:JsonProperty("client_secret")
    @field:JsonAlias("clientSecret")
    val clientSecret: String? = null,
)
