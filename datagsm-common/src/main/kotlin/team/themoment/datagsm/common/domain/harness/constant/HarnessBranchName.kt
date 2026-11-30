package team.themoment.datagsm.common.domain.harness.constant

/**
 * 요청으로 받는 브랜치 이름은 GitHub API 경로에 그대로 들어가므로 git 브랜치 규칙 중 안전한 부분집합만 허용한다.
 * `..`, `//`, 앞뒤 `/`·`.`, `-`로 시작, `.lock`으로 끝나는 이름과 영문·숫자·`._/-` 밖의 문자는 받지 않는다.
 */
object HarnessBranchName {
    const val PATTERN = """^(?![-./])(?!.*//)(?!.*\.\.)(?!.*/\.)(?!.*[/.]$)(?!.*\.lock$)[A-Za-z0-9._/-]+$"""
    const val INVALID_MESSAGE = "올바른 브랜치 이름이 아닙니다."
}
