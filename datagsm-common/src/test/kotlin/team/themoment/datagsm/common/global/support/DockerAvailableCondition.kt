package team.themoment.datagsm.common.global.support

import io.kotest.core.annotation.Condition
import io.kotest.core.spec.Spec
import org.testcontainers.DockerClientFactory
import kotlin.reflect.KClass

// Testcontainers를 쓰는 테스트에 붙인다.
// 로컬에서는 Docker가 없으면 건너뛰지만, CI에서는 건너뛰지 않고 실행해 Docker가 없으면 실패로 드러나게 한다.
class DockerAvailableCondition : Condition {
    override fun evaluate(kclass: KClass<out Spec>): Boolean =
        System.getenv("CI") == "true" || DockerClientFactory.instance().isDockerAvailable
}
