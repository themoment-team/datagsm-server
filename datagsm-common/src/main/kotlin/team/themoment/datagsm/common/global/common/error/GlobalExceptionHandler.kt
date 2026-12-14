package team.themoment.datagsm.common.global.common.error

import jakarta.servlet.http.HttpServletRequest
import jakarta.validation.ConstraintViolationException
import org.springframework.core.env.Environment
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.security.access.AccessDeniedException
import org.springframework.security.authorization.AuthorizationDeniedException
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.context.request.RequestContextHolder
import org.springframework.web.context.request.ServletRequestAttributes
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException
import org.springframework.web.multipart.MaxUploadSizeExceededException
import org.springframework.web.servlet.NoHandlerFoundException
import org.springframework.web.servlet.config.annotation.EnableWebMvc
import org.thymeleaf.TemplateEngine
import org.thymeleaf.context.Context
import team.themoment.datagsm.common.domain.oauth.dto.response.OAuthErrorResDto
import team.themoment.datagsm.common.domain.oauth.exception.OAuthException
import team.themoment.datagsm.common.global.common.discord.error.DiscordErrorNotificationService
import team.themoment.sdk.exception.ExpectedException
import team.themoment.sdk.logging.logger.logger
import team.themoment.sdk.response.CommonApiResponse
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

@EnableWebMvc
@RestControllerAdvice
class GlobalExceptionHandler(
    private val discordErrorNotificationService: DiscordErrorNotificationService? = null,
    private val environment: Environment,
    private val errorMessageResolver: ErrorMessageResolver,
    private val templateEngine: TemplateEngine,
) {
    @ExceptionHandler(OAuthException::class)
    fun handleOAuthException(
        ex: OAuthException,
        request: HttpServletRequest,
    ): ResponseEntity<*> {
        logger().warn("Caught OAuth error with code {} and description {}", ex.error, ex.errorDescription)
        logger().trace("OAuth Error Details ", ex)

        val acceptHeader = request.getHeader(HttpHeaders.ACCEPT) ?: ""
        if (acceptHeader.contains(MediaType.TEXT_HTML_VALUE) && !isOAuthTokenEndpoint()) {
            val status = ex.httpStatus
            val context = Context()
            context.setVariable("statusCode", status.value())
            context.setVariable("error", status.reasonPhrase)
            context.setVariable("message", errorMessageResolver.resolveMessage(status))
            context.setVariable("path", request.requestURI)
            val html = templateEngine.process("error", context)
            return ResponseEntity
                .status(status)
                .contentType(MediaType(MediaType.TEXT_HTML, StandardCharsets.UTF_8))
                .body(html)
        }

        return ResponseEntity.status(ex.httpStatus).body(
            OAuthErrorResDto(
                error = ex.error,
                errorDescription = ex.errorDescription,
                errorUri = null,
            ),
        )
    }

    @ExceptionHandler(ExpectedException::class)
    fun expectedException(ex: ExpectedException): ResponseEntity<CommonApiResponse<Nothing>> {
        logger().warn("ExpectedException occurred with message {}", ex.message)
        logger().trace("ExpectedException details", ex)
        return createErrorResponse(ex.statusCode, ex.message ?: "오류가 발생했습니다.")
    }

    @ExceptionHandler(MethodArgumentNotValidException::class)
    fun validationException(ex: MethodArgumentNotValidException): ResponseEntity<*> {
        logger().warn("Validation failed {}", ex.message)
        logger().trace("Validation failed details", ex)

        if (isOAuthTokenEndpoint()) {
            val errorResponse =
                OAuthErrorResDto(
                    error = "invalid_request",
                    errorDescription = extractValidationErrorMessage(ex),
                    errorUri = null,
                )
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errorResponse)
        }

        return createErrorResponse(HttpStatus.BAD_REQUEST, extractValidationErrorMessage(ex))
    }

    @ExceptionHandler(HttpMessageNotReadableException::class)
    fun httpMessageNotReadableException(ex: HttpMessageNotReadableException): ResponseEntity<CommonApiResponse<Nothing>> {
        logger().warn("Invalid request body {}", ex.message)
        logger().trace("Invalid request body details", ex)
        return createErrorResponse(HttpStatus.BAD_REQUEST, "요청 본문 형식이 올바르지 않습니다.")
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException::class)
    fun methodArgumentTypeMismatchException(ex: MethodArgumentTypeMismatchException): ResponseEntity<CommonApiResponse<Nothing>> {
        logger().warn("Rejected request argument with mismatched type {}", ex.message)
        logger().trace("Rejected request argument with mismatched type details", ex)
        return createErrorResponse(HttpStatus.BAD_REQUEST, "요청 값의 형식이 올바르지 않습니다.")
    }

    @ExceptionHandler(ConstraintViolationException::class)
    fun validationException(ex: ConstraintViolationException): ResponseEntity<CommonApiResponse<Nothing>> {
        logger().warn("Field validation failed {}", ex.message)
        logger().trace("Field validation failed details", ex)
        return createErrorResponse(HttpStatus.BAD_REQUEST, "필드 유효성 검증에 실패했습니다.")
    }

    @ExceptionHandler(AuthorizationDeniedException::class, AccessDeniedException::class)
    fun authorizationDeniedException(ex: Exception): ResponseEntity<CommonApiResponse<Nothing>> {
        logger().warn("Authorization denied {}", ex.message)
        logger().trace("Authorization denied details", ex)
        return createErrorResponse(HttpStatus.FORBIDDEN, "접근 권한이 부족합니다.")
    }

    @ExceptionHandler(IllegalStateException::class)
    fun illegalStateException(ex: IllegalStateException): ResponseEntity<CommonApiResponse<Nothing>> {
        if (ex.message?.contains("creationTime key must not be null") == true) {
            logger().warn("Corrupted session detected treating as invalid session {}", ex.message)
            return createErrorResponse(HttpStatus.UNAUTHORIZED, "세션이 유효하지 않거나 만료되었습니다.")
        }
        return unExpectedException(ex)
    }

    @ExceptionHandler(RuntimeException::class)
    fun unExpectedException(ex: RuntimeException): ResponseEntity<CommonApiResponse<Nothing>> {
        logger().error("Unexpected exception occurred", ex)

        discordErrorNotificationService?.notifyError(
            exception = ex,
            context = "An unexpected runtime exception occurred in the application.",
            additionalInfo =
                mapOf(
                    "Thread" to Thread.currentThread().name,
                    "Request URI" to getCurrentRequestUri(),
                    "Profile" to getActiveProfile(),
                ),
        )

        return createErrorResponse(HttpStatus.INTERNAL_SERVER_ERROR, "서버 내부 오류가 발생했습니다.")
    }

    @ExceptionHandler(NoHandlerFoundException::class)
    fun noHandlerFoundException(ex: NoHandlerFoundException): ResponseEntity<CommonApiResponse<Nothing>> {
        logger().warn("No handler found for endpoint {}", ex.message)
        logger().trace("No handler found for endpoint details", ex)
        return createErrorResponse(HttpStatus.NOT_FOUND, "요청하신 엔드포인트를 찾을 수 없습니다.")
    }

    @ExceptionHandler(MaxUploadSizeExceededException::class)
    fun maxUploadSizeExceededException(ex: MaxUploadSizeExceededException): ResponseEntity<CommonApiResponse<Nothing>> {
        logger().warn("File upload size exceeded {}", ex.message)
        logger().trace("File upload size exceeded details", ex)
        return createErrorResponse(HttpStatus.BAD_REQUEST, "파일 크기가 허용 범위를 초과했습니다.")
    }

    private fun createErrorResponse(
        status: HttpStatus,
        message: String,
    ): ResponseEntity<CommonApiResponse<Nothing>> =
        ResponseEntity
            .status(status)
            .body(CommonApiResponse.error(message, status))

    private fun getCurrentRequestUri(): String =
        try {
            val requestAttributes = RequestContextHolder.getRequestAttributes() as? ServletRequestAttributes
            URLDecoder.decode(requestAttributes?.request?.requestURI, StandardCharsets.UTF_8) ?: "Unknown"
        } catch (_: Exception) {
            "Unable to get request URI"
        }

    private fun getActiveProfile(): String = environment.activeProfiles.firstOrNull() ?: "default"

    private fun isOAuthTokenEndpoint(): Boolean {
        val requestUri = getCurrentRequestUri()
        return requestUri == "/v1/oauth/token" || requestUri == "/v1/oauth/revoke"
    }

    private fun extractValidationErrorMessage(ex: MethodArgumentNotValidException): String {
        val fieldErrors =
            ex.bindingResult.fieldErrors
                .joinToString(", ") { it.defaultMessage ?: "" }
        val globalErrors =
            ex.bindingResult.globalErrors
                .joinToString(", ") { it.defaultMessage ?: "" }

        return when {
            fieldErrors.isNotEmpty() -> fieldErrors
            globalErrors.isNotEmpty() -> globalErrors
            else -> "유효성 검증에 실패했습니다."
        }
    }
}
