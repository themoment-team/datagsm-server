package team.themoment.datagsm.web.domain.client.service.impl

import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import team.themoment.datagsm.common.domain.account.entity.constant.AccountRole
import team.themoment.datagsm.common.domain.client.dto.request.ModifyClientReqDto
import team.themoment.datagsm.common.domain.client.dto.response.ClientResDto
import team.themoment.datagsm.common.domain.client.repository.ClientJpaRepository
import team.themoment.datagsm.web.domain.client.service.ModifyClientService
import team.themoment.datagsm.web.domain.client.validator.OauthScopeValidator
import team.themoment.datagsm.web.global.security.mfa.MfaGuard
import team.themoment.datagsm.web.global.security.provider.CurrentUserProvider
import team.themoment.sdk.exception.ExpectedException

@Service
class ModifyClientServiceImpl(
    private val clientJpaRepository: ClientJpaRepository,
    private val currentUserProvider: CurrentUserProvider,
    private val oauthScopeValidator: OauthScopeValidator,
    private val mfaGuard: MfaGuard,
) : ModifyClientService {
    @Transactional
    override fun execute(
        clientId: String,
        reqDto: ModifyClientReqDto,
    ): ClientResDto {
        // 동시 수정에서 변경이 사라지거나 섞이지 않게 client 행을 잠그고 시작한다.
        // ClientJpaEntity는 @DynamicUpdate가 없어 이름·서비스명·리다이렉트 URL도 전체 컬럼으로 UPDATE되고,
        // scopes는 flush 시 스냅샷 대비 차이만 반영되므로 scope를 바꾸지 않는 요청에도 잠금이 필요하다.
        val client =
            clientJpaRepository.findByIdForUpdate(clientId)
                ?: throw ExpectedException("Id에 해당하는 Client를 찾지 못했습니다.", HttpStatus.NOT_FOUND)
        val currentAccount = currentUserProvider.getCurrentAccount()

        val isAdmin = currentAccount.role == AccountRole.ADMIN || currentAccount.role == AccountRole.ROOT

        if (client.account != currentAccount && !isAdmin) {
            throw ExpectedException("Client 변경 권한이 없습니다.", HttpStatus.FORBIDDEN)
        }

        reqDto.scopes?.let {
            // 컨트롤러의 @Size 검증을 거치지 않는 호출에서도 클라이언트 권한이 전부 비워지지 않게 막는다.
            if (it.isEmpty()) {
                throw ExpectedException("OAuth 권한은 최소 1개 이상이어야 합니다.", HttpStatus.BAD_REQUEST)
            }
            oauthScopeValidator.validate(it)
        }

        // 화면이 바꾸지 않은 값도 함께 보내므로, 토큰을 가로채거나 권한을 넓힐 수 있는 값이 실제로 바뀔 때만 요구한다.
        if ((reqDto.redirectUrls ?: client.redirectUrls) != client.redirectUrls || (reqDto.scopes ?: client.scopes) != client.scopes) {
            mfaGuard.require()
        }

        client.apply {
            clientName = reqDto.clientName ?: clientName
            serviceName = reqDto.serviceName ?: serviceName
            redirectUrls = reqDto.redirectUrls ?: redirectUrls
            reqDto.scopes?.let {
                scopes.clear()
                scopes.addAll(it)
            }
        }

        return ClientResDto(
            id = client.id,
            clientName = client.clientName,
            serviceName = client.serviceName,
            redirectUrl = client.redirectUrls,
            scopes = client.scopes,
        )
    }
}
