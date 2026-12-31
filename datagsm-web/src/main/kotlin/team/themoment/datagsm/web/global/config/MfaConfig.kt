package team.themoment.datagsm.web.global.config

import io.swagger.v3.oas.models.responses.ApiResponse
import org.springdoc.core.customizers.GlobalOperationCustomizer
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.web.servlet.config.annotation.InterceptorRegistry
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer
import team.themoment.datagsm.web.global.security.mfa.RequireMfa
import team.themoment.datagsm.web.global.security.mfa.RequireMfaInterceptor

@Configuration
class MfaConfig(
    private val requireMfaInterceptor: RequireMfaInterceptor,
) : WebMvcConfigurer {
    override fun addInterceptors(registry: InterceptorRegistry) {
        registry.addInterceptor(requireMfaInterceptor)
    }

    // 대상 API마다 428 응답을 적지 않아도 문서에 표시되게 한다.
    @Bean
    fun requireMfaOperationCustomizer(): GlobalOperationCustomizer =
        GlobalOperationCustomizer { operation, handlerMethod ->
            if (handlerMethod.hasMethodAnnotation(RequireMfa::class.java)) {
                operation.responses.addApiResponse("428", ApiResponse().description("추가 인증 필요"))
            }
            operation
        }
}
