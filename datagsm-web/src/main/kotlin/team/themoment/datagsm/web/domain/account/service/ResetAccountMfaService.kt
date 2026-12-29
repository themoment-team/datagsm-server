package team.themoment.datagsm.web.domain.account.service

interface ResetAccountMfaService {
    fun execute(accountId: Long)
}
