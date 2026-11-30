package team.themoment.datagsm.web.domain.harness.dto.internal

data class HarnessConfigChange(
    val config: HarnessSyncConfig,
    val content: String,
    // 동기화 결과나 설정 값이 실제로 달라지는지. 주석·키 순서처럼 파일 모양만 다른 경우는 바뀌지 않은 것으로 본다
    val changed: Boolean,
    val addedItemIds: List<String>,
    val removedItemIds: List<String>,
    val removedStaleOverrideIds: List<String>,
)
