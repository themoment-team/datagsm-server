package team.themoment.datagsm.common.domain.serverstatus.entity.constant

/**
 * 한 구간에 여러 상태가 섞여 있으면 [severity]가 가장 높은 상태를 대표 상태로 쓴다.
 * 장애 > 배포 중 > 정상 > 기록 없음 순이다.
 */
enum class ServerStatus(
    val severity: Int,
) {
    OPERATIONAL(1),
    DEPLOYING(2),
    OUTAGE(3),
    NO_DATA(0),
    ;

    companion object {
        fun mostSevereOf(statuses: Collection<ServerStatus>): ServerStatus = statuses.maxByOrNull { it.severity } ?: NO_DATA
    }
}
