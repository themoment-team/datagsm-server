package team.themoment.datagsm.web.global.data

import org.springframework.boot.context.properties.ConfigurationProperties

/**
 * AI 하네스 API가 GitHub App으로 인증하고 하네스 원본을 읽는 데 쓰는 설정.
 * App 자격 증명이 없는 환경에서도 서버는 뜨고, 하네스 API를 호출할 때만 실패한다.
 */
@ConfigurationProperties(prefix = "harness")
data class HarnessEnvironment(
    val githubApp: GithubApp = GithubApp(),
    val source: Source = Source(),
    val sync: Sync = Sync(),
    val syncTargets: SyncTargets = SyncTargets(),
) {
    data class GithubApp(
        val id: String = "",
        // 환경 변수로 넘길 때 줄바꿈을 `\n`으로 적는 경우가 많아 읽을 때 복원한다
        val privateKey: String = "",
    ) {
        val isConfigured: Boolean
            get() = id.isNotBlank() && privateKey.isNotBlank()

        // data class 기본 toString이 로그나 예외 메시지로 개인 키를 내보내지 않게 가린다
        override fun toString(): String = "GithubApp(id=$id, privateKey=${if (privateKey.isBlank()) "" else "[MASKED]"})"
    }

    data class Source(
        val repository: String = "themoment-team/datagsm-server",
        // 동기화 워크플로가 배포하는 브랜치와 같아야 화면과 실제 동기화 결과가 일치한다
        val ref: String = "master",
        val manifestPath: String = "harness/sync-manifest.yml",
    ) {
        val owner: String get() = repository.substringBefore('/')
        val repo: String get() = repository.substringAfter('/')
    }

    /**
     * "지금 동기화"가 원본 레포의 동기화 워크플로를 실행할 때 쓰는 설정. 워크플로는 [Source.repository]의 [Source.ref]에서 실행한다.
     * App에 Actions 권한을 주면 App이 설치된 모든 레포에 권한이 생기므로, 원본 레포에만 Actions 읽기·쓰기 권한이 있는 토큰을 따로 쓴다.
     */
    data class Sync(
        val token: String = "",
        val workflow: String = "datagsm-harness-sync.yaml",
    ) {
        val isConfigured: Boolean
            get() = token.isNotBlank()

        override fun toString(): String = "Sync(token=${if (token.isBlank()) "" else "[MASKED]"}, workflow=$workflow)"
    }

    data class SyncTargets(
        // 동기화 워크플로가 대상 레포 목록을 받을 때 쓰는 공유 토큰. 비어 있으면 목록 API를 열지 않는다
        val token: String = "",
    ) {
        override fun toString(): String = "SyncTargets(token=${if (token.isBlank()) "" else "[MASKED]"})"
    }
}
