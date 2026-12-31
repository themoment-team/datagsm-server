package team.themoment.datagsm.oauth.authorization.domain.mfa.component

import org.springframework.dao.DataAccessException
import org.springframework.http.HttpStatus
import org.springframework.security.web.webauthn.api.AttestationConveyancePreference
import org.springframework.security.web.webauthn.api.AuthenticatorAssertionResponse
import org.springframework.security.web.webauthn.api.AuthenticatorAttestationResponse
import org.springframework.security.web.webauthn.api.AuthenticatorSelectionCriteria
import org.springframework.security.web.webauthn.api.AuthenticatorTransport
import org.springframework.security.web.webauthn.api.Bytes
import org.springframework.security.web.webauthn.api.CredentialRecord
import org.springframework.security.web.webauthn.api.PublicKeyCredential
import org.springframework.security.web.webauthn.api.PublicKeyCredentialCreationOptions
import org.springframework.security.web.webauthn.api.PublicKeyCredentialDescriptor
import org.springframework.security.web.webauthn.api.PublicKeyCredentialParameters
import org.springframework.security.web.webauthn.api.PublicKeyCredentialRequestOptions
import org.springframework.security.web.webauthn.api.PublicKeyCredentialRpEntity
import org.springframework.security.web.webauthn.api.ResidentKeyRequirement
import org.springframework.security.web.webauthn.api.UserVerificationRequirement
import org.springframework.security.web.webauthn.jackson.WebauthnJacksonModule
import org.springframework.security.web.webauthn.management.ImmutableRelyingPartyRegistrationRequest
import org.springframework.security.web.webauthn.management.RelyingPartyAuthenticationRequest
import org.springframework.security.web.webauthn.management.RelyingPartyPublicKey
import org.springframework.security.web.webauthn.management.Webauthn4JRelyingPartyOperations
import org.springframework.stereotype.Component
import team.themoment.datagsm.common.domain.account.entity.AccountJpaEntity
import team.themoment.datagsm.oauth.authorization.global.data.MfaEnvironment
import team.themoment.sdk.exception.ExpectedException
import team.themoment.sdk.logging.logger.logger
import tools.jackson.core.type.TypeReference
import tools.jackson.databind.json.JsonMapper
import java.time.Duration

/**
 * 패스키 등록·인증의 옵션 생성과 응답 검증.
 *
 * 옵션은 challenge만 저장해 두고 검증할 때 같은 메서드로 다시 만든다.
 * userVerification은 Spring 기본값(PREFERRED)이면 지문이나 PIN 없이도 통과하므로 REQUIRED로 고정한다.
 */
@Component
class PasskeyAuthenticator(
    private val passkeyUserEntityRepository: PasskeyUserEntityRepository,
    private val passkeyCredentialRepository: PasskeyCredentialRepository,
    private val mfaEnvironment: MfaEnvironment,
) {
    private val relyingParty =
        PublicKeyCredentialRpEntity
            .builder()
            .id(mfaEnvironment.rpId)
            .name("DataGSM")
            .build()
    private val relyingPartyOperations =
        Webauthn4JRelyingPartyOperations(
            passkeyUserEntityRepository,
            passkeyCredentialRepository,
            relyingParty,
            mfaEnvironment.allowedOrigins,
        )
    private val jsonMapper = JsonMapper.builder().addModule(WebauthnJacksonModule()).build()

    fun generateChallenge(): String = Bytes.random().toBase64UrlString()

    fun createRegistrationOptions(
        account: AccountJpaEntity,
        challenge: String,
    ): Map<String, Any?> = toJson(registrationOptions(account, challenge))

    fun createAuthenticationOptions(
        account: AccountJpaEntity,
        challenge: String,
    ): Map<String, Any?> = toJson(authenticationOptions(account, challenge))

    fun register(
        account: AccountJpaEntity,
        challenge: String,
        label: String,
        credential: Map<String, Any?>,
    ): CredentialRecord =
        rejectInvalidCredential("패스키를 등록하지 못했습니다. 다시 시도해주세요.") {
            val publicKeyCredential =
                jsonMapper.convertValue(
                    dropUnknownTransports(credential),
                    object : TypeReference<PublicKeyCredential<AuthenticatorAttestationResponse>>() {},
                )
            relyingPartyOperations.registerCredential(
                ImmutableRelyingPartyRegistrationRequest(
                    registrationOptions(account, challenge),
                    RelyingPartyPublicKey(publicKeyCredential, label),
                ),
            )
        }

    fun authenticate(
        account: AccountJpaEntity,
        challenge: String,
        credential: Map<String, Any?>,
    ) {
        val message = "패스키 인증에 실패했습니다."
        val userEntity =
            rejectInvalidCredential(message) {
                val publicKeyCredential =
                    jsonMapper.convertValue(
                        credential,
                        object : TypeReference<PublicKeyCredential<AuthenticatorAssertionResponse>>() {},
                    )
                relyingPartyOperations.authenticate(
                    RelyingPartyAuthenticationRequest(authenticationOptions(account, challenge), publicKeyCredential),
                )
            }
        // 허용 목록이 비면 라이브러리가 모든 사용자의 패스키를 받으므로, 주인이 맞는지 직접 확인한다.
        if (userEntity.id != PasskeyUserEntityRepository.toUserEntity(account).id) {
            throw ExpectedException(message, HttpStatus.BAD_REQUEST)
        }
    }

    private fun registrationOptions(
        account: AccountJpaEntity,
        challenge: String,
    ): PublicKeyCredentialCreationOptions =
        PublicKeyCredentialCreationOptions
            .builder()
            .rp(relyingParty)
            .user(PasskeyUserEntityRepository.toUserEntity(account))
            .challenge(Bytes.fromBase64(challenge))
            .pubKeyCredParams(
                PublicKeyCredentialParameters.EdDSA,
                PublicKeyCredentialParameters.ES256,
                PublicKeyCredentialParameters.RS256,
            ).authenticatorSelection(
                AuthenticatorSelectionCriteria
                    .builder()
                    .userVerification(UserVerificationRequirement.REQUIRED)
                    .residentKey(ResidentKeyRequirement.REQUIRED)
                    .build(),
            ).attestation(AttestationConveyancePreference.NONE)
            .excludeCredentials(credentialDescriptors(account))
            .timeout(TIMEOUT)
            .build()

    private fun authenticationOptions(
        account: AccountJpaEntity,
        challenge: String,
    ): PublicKeyCredentialRequestOptions =
        PublicKeyCredentialRequestOptions
            .builder()
            .rpId(relyingParty.id)
            .challenge(Bytes.fromBase64(challenge))
            .allowCredentials(credentialDescriptors(account))
            .userVerification(UserVerificationRequirement.REQUIRED)
            .timeout(TIMEOUT)
            .build()

    private fun credentialDescriptors(account: AccountJpaEntity): List<PublicKeyCredentialDescriptor> =
        passkeyCredentialRepository.findByUserId(PasskeyUserEntityRepository.toUserEntity(account).id).map {
            PublicKeyCredentialDescriptor
                .builder()
                .id(it.credentialId)
                .transports(it.transports)
                .build()
        }

    // 라이브러리는 모르는 transport가 하나라도 있으면 등록을 거부하지만, 브라우저가 새 값을 추가할 수 있어 무시한다.
    private fun dropUnknownTransports(credential: Map<String, Any?>): Map<String, Any?> {
        val response = credential["response"] as? Map<*, *> ?: return credential
        val transports = response["transports"] as? List<*> ?: return credential
        val knownTransports = AuthenticatorTransport.values().map { it.value }
        return credential + ("response" to response + ("transports" to transports.filter { it in knownTransports }))
    }

    private fun toJson(options: Any): Map<String, Any?> = jsonMapper.convertValue(options, object : TypeReference<Map<String, Any?>>() {})

    // 변환·검증 실패는 라이브러리마다 예외 타입이 달라 한꺼번에 잘못된 요청으로 바꾸되, DB 장애는 숨기지 않는다.
    private fun <T> rejectInvalidCredential(
        message: String,
        block: () -> T,
    ): T =
        try {
            block()
        } catch (e: DataAccessException) {
            throw e
        } catch (e: RuntimeException) {
            logger().warn("Rejected passkey credential with message {}", e.message, e)
            throw ExpectedException(message, HttpStatus.BAD_REQUEST)
        }

    companion object {
        private val TIMEOUT = Duration.ofMinutes(5)
    }
}
