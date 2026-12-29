package team.themoment.datagsm.oauth.authorization.domain.mfa.service.impl

import org.springframework.stereotype.Service
import team.themoment.datagsm.common.domain.mfa.repository.TrustedDeviceRedisRepository
import team.themoment.datagsm.oauth.authorization.domain.mfa.service.DeleteTrustedDevicesService
import team.themoment.datagsm.oauth.authorization.global.security.authentication.principal.OauthUserPrincipal

@Service
class DeleteTrustedDevicesServiceImpl(
    private val trustedDeviceRedisRepository: TrustedDeviceRedisRepository,
) : DeleteTrustedDevicesService {
    // 기기를 잃어버렸을 때 바로 쓸 수 있어야 하고 해제는 보안을 낮추지 않으므로, 추가 인증을 요구하지 않는다.
    override fun execute(principal: OauthUserPrincipal) {
        trustedDeviceRedisRepository.deleteAll(trustedDeviceRedisRepository.findAllByEmail(principal.email))
    }
}
