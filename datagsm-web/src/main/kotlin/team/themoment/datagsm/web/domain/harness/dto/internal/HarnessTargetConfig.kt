package team.themoment.datagsm.web.domain.harness.dto.internal

/** 설정 PR을 보낼 브랜치와 그 브랜치의 현재 설정. 미리보기와 PR 생성은 이 설정을 기준으로 비교한다 */
data class HarnessTargetConfig(
    val branch: String,
    val headSha: String,
    val configSource: String?,
    val config: HarnessSyncConfig,
)
