package team.themoment.datagsm.openapi.global.security.config

import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity
import org.springframework.security.config.annotation.web.configurers.CsrfConfigurer
import org.springframework.security.config.annotation.web.configurers.FormLoginConfigurer
import org.springframework.security.config.annotation.web.configurers.HttpBasicConfigurer
import org.springframework.security.config.annotation.web.configurers.LogoutConfigurer
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.core.annotation.AnnotationTemplateExpressionDefaults
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter
import org.springframework.web.cors.CorsConfigurationSource
import team.themoment.datagsm.common.domain.auth.repository.ApiKeyJpaRepository
import team.themoment.datagsm.openapi.global.security.filter.ApiKeyAuthenticationFilter
import team.themoment.datagsm.openapi.global.security.filter.ApiKeyUsageTrackingFilter
import team.themoment.datagsm.openapi.global.security.filter.RateLimitFilter
import team.themoment.datagsm.openapi.global.security.handler.CustomAuthenticationEntryPoint
import team.themoment.datagsm.openapi.global.security.provider.CurrentUserProvider
import team.themoment.datagsm.openapi.global.security.service.ApiKeyUsageRecorder
import team.themoment.datagsm.openapi.global.security.service.RateLimitService
import tools.jackson.databind.ObjectMapper

@Configuration
@EnableWebSecurity
@EnableMethodSecurity(prePostEnabled = true)
class SecurityConfig(
    @param:Qualifier("configure") private val corsConfigurationSource: CorsConfigurationSource,
    private val apiKeyJpaRepository: ApiKeyJpaRepository,
    private val customAuthenticationEntryPoint: CustomAuthenticationEntryPoint,
    private val rateLimitService: RateLimitService,
    private val apiKeyUsageRecorder: ApiKeyUsageRecorder,
    private val objectMapper: ObjectMapper,
    private val currentUserProvider: CurrentUserProvider,
) {
    @Bean
    fun securityFilterChain(http: HttpSecurity): SecurityFilterChain {
        http
            .csrf(CsrfConfigurer<*>::disable)
            .cors { it.configurationSource(corsConfigurationSource) }
            .httpBasic(HttpBasicConfigurer<*>::disable)
            .formLogin(FormLoginConfigurer<*>::disable)
            .logout(LogoutConfigurer<*>::disable)
            .sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
            .exceptionHandling { it.authenticationEntryPoint(customAuthenticationEntryPoint) }
            .addFilterBefore(
                ApiKeyAuthenticationFilter(apiKeyJpaRepository, objectMapper),
                UsernamePasswordAuthenticationFilter::class.java,
            ).addFilterAfter(
                ApiKeyUsageTrackingFilter(apiKeyUsageRecorder),
                ApiKeyAuthenticationFilter::class.java,
            ).addFilterAfter(
                RateLimitFilter(rateLimitService, objectMapper),
                ApiKeyUsageTrackingFilter::class.java,
            ).authorizeHttpRequests {
                it.anyRequest().permitAll()
            }

        return http.build()
    }

    @Bean
    fun annotationTemplateExpressionDefaults() = AnnotationTemplateExpressionDefaults()
}
