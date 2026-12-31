package team.themoment.datagsm.oauth.authorization.global.template

enum class EmailTemplate(
    val subject: String,
    val bodyTemplate: String,
) {
    SIGNUP(
        subject = "DataGSM 인증 코드",
        bodyTemplate = "인증 코드는 %s 입니다. 5분 이내로 입력해주세요.",
    ),
    PASSWORD_RESET(
        subject = "DataGSM 비밀번호 재설정 코드",
        bodyTemplate = "비밀번호 재설정 인증 코드는 %s 입니다. 5분 이내로 입력해주세요.",
    ),
    MFA(
        subject = "DataGSM 추가 인증 코드",
        bodyTemplate = "중요 작업을 위한 추가 인증 코드는 %s 입니다. 5분 이내로 입력해주세요. 본인이 요청하지 않았다면 비밀번호를 변경해주세요.",
    ),
    MFA_LOGIN(
        subject = "DataGSM 로그인 인증 코드",
        bodyTemplate = "새 기기에서 로그인하기 위한 인증 코드는 %s 입니다. 5분 이내로 입력해주세요. 본인이 로그인하지 않았다면 비밀번호를 변경해주세요.",
    ),
    PASSKEY_REGISTERED(
        subject = "DataGSM 패스키 등록 알림",
        bodyTemplate = "계정에 새 패스키가 등록되었습니다. 본인이 등록하지 않았다면 비밀번호를 변경하고 관리자에게 문의해주세요.",
    ),
    PASSKEY_DELETED(
        subject = "DataGSM 패스키 삭제 알림",
        bodyTemplate = "계정에서 패스키가 삭제되었습니다. 본인이 삭제하지 않았다면 비밀번호를 변경하고 관리자에게 문의해주세요.",
    ),
    ;

    fun formatBody(code: String): String = bodyTemplate.format(code)
}
