package team.themoment.datagsm.web.global.security.mfa

import io.kotest.assertions.withClue
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider
import org.springframework.core.annotation.AnnotatedElementUtils
import org.springframework.core.type.filter.AnnotationTypeFilter
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestMethod
import org.springframework.web.bind.annotation.RestController

/**
 * 데이터를 바꾸는 API가 추가 인증 여부를 정하지 않은 채 머지되는 것을 막는다.
 */
class RequireMfaConventionTest :
    DescribeSpec({
        val endpoints =
            ClassPathScanningCandidateComponentProvider(false)
                .apply { addIncludeFilter(AnnotationTypeFilter(RestController::class.java)) }
                .findCandidateComponents("team.themoment.datagsm.web")
                .map { Class.forName(it.beanClassName) }
                .flatMap { controller ->
                    val base =
                        AnnotatedElementUtils
                            .findMergedAnnotation(
                                controller,
                                RequestMapping::class.java,
                            )?.path
                            ?.firstOrNull()
                            .orEmpty()
                    controller.declaredMethods.mapNotNull { method ->
                        AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping::class.java)?.let {
                            Endpoint(
                                httpMethod = it.method.single(),
                                path = base + it.path.firstOrNull().orEmpty(),
                                requiresMfa = method.isAnnotationPresent(RequireMfa::class.java),
                            )
                        }
                    }
                }

        describe("web 모듈의 컨트롤러는") {
            it("추가 인증을 요구하지 않는 쓰기 API가 예외 목록과 정확히 같아야 한다") {
                withClue("새 쓰기 API에는 @RequireMfa를 붙이고, 필요 없으면 사유와 함께 EXEMPT에 등록하세요.") {
                    endpoints
                        .filter { it.httpMethod != RequestMethod.GET && !it.requiresMfa }
                        .map { it.name }
                        .toSet() shouldBe EXEMPT.values.flatten().toSet()
                }
            }

            it("전체 명단을 내려받는 조회 API에는 추가 인증을 요구해야 한다") {
                endpoints
                    .filter { it.httpMethod == RequestMethod.GET && it.requiresMfa }
                    .map { it.name }
                    .toSet() shouldBe setOf("GET /v1/students/exports/excel", "GET /v1/clubs/exports/excel")
            }
        }
    }) {
    private data class Endpoint(
        val httpMethod: RequestMethod,
        val path: String,
        val requiresMfa: Boolean,
    ) {
        val name = "$httpMethod $path"
    }

    private companion object {
        /** 사유 → API */
        val EXEMPT: Map<String, List<String>> =
            mapOf(
                "값이 실제로 바뀔 때만 서비스에서 MfaGuard를 직접 호출함" to listOf("PATCH /v1/clients/{clientId}"),
                "새로 만들 뿐 기존 서비스에 영향이 없음" to listOf("POST /v1/clients", "POST /v1/applications"),
                "관리자의 일상적인 단건 작업" to
                    listOf(
                        "DELETE /v1/accounts/{accountId}/approval",
                        "POST /v1/students",
                        "PUT /v1/students/{studentId}",
                        "POST /v1/clubs",
                        "PUT /v1/clubs/{clubId}",
                        "DELETE /v1/clubs/{clubId}",
                        "POST /v1/projects",
                        "POST /v1/projects/{projectId}/end",
                        "POST /v1/projects/{projectId}/reactivate",
                        "POST /v1/projects/requests/{requestId}/reject",
                        "POST /v1/projects/deletion-requests/{requestId}/reject",
                        "POST /v1/students/requests/{requestId}/reject",
                    ),
                "본인 정보 중 위험이 낮은 값" to listOf("PATCH /v1/students/me/specialty", "PATCH /v1/students/me/github-id"),
                "관리자 승인을 거치는 신청" to
                    listOf(
                        "POST /v1/students/me/projects",
                        "PUT /v1/students/me/projects/{projectId}",
                        "POST /v1/students/me/projects/{projectId}/deletion-requests",
                        "POST /v1/students/me/projects/{projectId}/deletion-permission/transfer",
                        "POST /v1/students/me/projects/icons/upload-url",
                        "POST /v1/students/me/requests",
                    ),
                "GitHub에서 PR로 검토한 뒤 반영됨" to
                    listOf(
                        "POST /v1/harness/repositories/{owner}/{repo}/config/preview",
                        "POST /v1/harness/repositories/{owner}/{repo}/config/pull-requests",
                        "POST /v1/harness/repositories/{owner}/{repo}/sync",
                    ),
                "prod에서 비활성화되는 개발용 API" to listOf("PATCH /v1/utility/accounts/role"),
            )
    }
}
