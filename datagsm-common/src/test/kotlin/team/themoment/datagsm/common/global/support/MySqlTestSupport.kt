package team.themoment.datagsm.common.global.support

import io.kotest.matchers.collections.shouldNotBeEmpty
import jakarta.persistence.Entity
import org.hibernate.SessionFactory
import org.hibernate.boot.MetadataSources
import org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy
import org.hibernate.boot.registry.StandardServiceRegistryBuilder
import org.springframework.boot.hibernate.SpringImplicitNamingStrategy
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider
import org.springframework.core.type.filter.AnnotationTypeFilter
import org.testcontainers.containers.GenericContainer
import org.testcontainers.containers.wait.strategy.Wait
import org.testcontainers.utility.DockerImageName
import java.time.Duration

internal object MySqlTestSupport {
    const val USERNAME = "root"
    const val PASSWORD = "root"
    private const val DATABASE = "datagsm"
    private const val MYSQL_PORT = 3306
    private const val ENTITY_PACKAGE = "team.themoment.datagsm.common.domain"

    fun startMysql(image: String): GenericContainer<Nothing> =
        GenericContainer<Nothing>(DockerImageName.parse(image)).apply {
            withEnv("MYSQL_ROOT_PASSWORD", PASSWORD)
            withEnv("MYSQL_DATABASE", DATABASE)
            withExposedPorts(MYSQL_PORT)
            // 초기화용 임시 서버(port: 0)나 X Plugin(port: 33060)이 아니라 실제 서버가 3306으로 뜬 뒤에 접속한다
            waitingFor(Wait.forLogMessage(".*ready for connections.*port: 3306\\s.*", 1))
            withStartupTimeout(Duration.ofMinutes(3))
            start()
        }

    fun jdbcUrl(container: GenericContainer<Nothing>): String =
        "jdbc:mysql://${container.host}:${container.getMappedPort(MYSQL_PORT)}/$DATABASE?serverTimezone=Asia/Seoul"

    // 앱은 네이밍 전략을 따로 설정하지 않으므로 Spring Boot 기본값과 같은 전략으로, @EntityScan과 같은 범위를 검사한다
    fun sessionFactory(url: String): SessionFactory {
        val registry =
            StandardServiceRegistryBuilder()
                .applySetting("hibernate.connection.url", url)
                .applySetting("hibernate.connection.username", USERNAME)
                .applySetting("hibernate.connection.password", PASSWORD)
                .applySetting("hibernate.physical_naming_strategy", CamelCaseToUnderscoresNamingStrategy::class.java.name)
                .applySetting("hibernate.implicit_naming_strategy", SpringImplicitNamingStrategy::class.java.name)
                .applySetting("hibernate.hbm2ddl.auto", "validate")
                .build()
        val sources = MetadataSources(registry)
        val entities =
            ClassPathScanningCandidateComponentProvider(false)
                .apply { addIncludeFilter(AnnotationTypeFilter(Entity::class.java)) }
                .findCandidateComponents(ENTITY_PACKAGE)
        // 엔티티를 하나도 찾지 못하면 아무것도 검사하지 않고 통과하므로 막는다
        entities.shouldNotBeEmpty()
        entities.forEach { sources.addAnnotatedClass(Class.forName(it.beanClassName)) }
        return sources.buildMetadata().buildSessionFactory()
    }
}
