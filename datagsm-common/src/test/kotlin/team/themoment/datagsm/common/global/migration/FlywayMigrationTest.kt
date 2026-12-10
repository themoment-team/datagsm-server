package team.themoment.datagsm.common.global.migration

import io.kotest.core.annotation.EnabledIf
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import jakarta.persistence.Converter
import jakarta.persistence.Entity
import org.flywaydb.core.Flyway
import org.hibernate.boot.MetadataSources
import org.hibernate.boot.registry.StandardServiceRegistryBuilder
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider
import org.springframework.core.type.filter.AnnotationTypeFilter
import org.testcontainers.containers.GenericContainer
import org.testcontainers.containers.wait.strategy.Wait
import org.testcontainers.utility.DockerImageName
import team.themoment.datagsm.common.domain.oauth.repository.DockerAvailableCondition
import java.time.Duration

/**
 * 빈 MySQL에 마이그레이션을 모두 적용한 뒤 Hibernate `validate`를 돌려, 배포 때 처음 드러날 오류를 PR에서 잡는다.
 * SQL 오류, 엔티티와 맞지 않는 마이그레이션, 같은 버전 번호의 중복, 이름 규칙을 어겨 조용히 무시되는 파일을 검사한다.
 * stage는 MySQL 8.0 컨테이너, prod는 RDS MySQL 8.4를 쓰므로 두 버전 모두 확인한다.
 */
@EnabledIf(DockerAvailableCondition::class)
class FlywayMigrationTest :
    DescribeSpec({

        val images = listOf("mysql:8.0", "mysql:8.4")

        fun startMysql(image: String): GenericContainer<Nothing> =
            GenericContainer<Nothing>(DockerImageName.parse(image)).apply {
                withEnv("MYSQL_ROOT_PASSWORD", PASSWORD)
                withEnv("MYSQL_DATABASE", DATABASE)
                withExposedPorts(MYSQL_PORT)
                // 초기화용 임시 서버(port: 0)가 아니라 실제 서버가 3306으로 뜬 뒤에 접속한다
                waitingFor(Wait.forLogMessage(".*ready for connections.*port: 3306.*", 1))
                withStartupTimeout(Duration.ofMinutes(3))
                start()
            }

        fun jdbcUrl(container: GenericContainer<Nothing>): String =
            "jdbc:mysql://${container.host}:${container.getMappedPort(MYSQL_PORT)}/$DATABASE?serverTimezone=Asia/Seoul"

        // 앱과 같은 네이밍 전략과 엔티티 범위(@EntityScan)로 스키마를 검사한다
        fun validateSchema(url: String) {
            val registry =
                StandardServiceRegistryBuilder()
                    .applySetting("hibernate.connection.url", url)
                    .applySetting("hibernate.connection.username", USERNAME)
                    .applySetting("hibernate.connection.password", PASSWORD)
                    .applySetting(
                        "hibernate.physical_naming_strategy",
                        "org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy",
                    ).applySetting(
                        "hibernate.implicit_naming_strategy",
                        "org.springframework.boot.hibernate.SpringImplicitNamingStrategy",
                    ).applySetting("hibernate.hbm2ddl.auto", "validate")
                    .build()
            val sources = MetadataSources(registry)
            val scanner =
                ClassPathScanningCandidateComponentProvider(false).apply {
                    addIncludeFilter(AnnotationTypeFilter(Entity::class.java))
                    addIncludeFilter(AnnotationTypeFilter(Converter::class.java))
                }
            scanner.findCandidateComponents(ENTITY_PACKAGE).forEach {
                sources.addAnnotatedClass(Class.forName(it.beanClassName))
            }
            sources.buildMetadata().buildSessionFactory().close()
        }

        describe("Flyway 마이그레이션은") {
            images.forEach { image ->
                context("빈 $image DB에 적용할 때") {
                    it("모든 마이그레이션이 성공하고 엔티티와 스키마가 일치해야 한다") {
                        // Given
                        val mysql = startMysql(image)
                        try {
                            val url = jdbcUrl(mysql)
                            val flyway =
                                Flyway
                                    .configure()
                                    .dataSource(url, USERNAME, PASSWORD)
                                    .validateMigrationNaming(true)
                                    .load()

                            // When
                            val result = flyway.migrate()

                            // Then
                            result.success shouldBe true
                            flyway
                                .info()
                                .pending()
                                .toList()
                                .shouldBeEmpty()
                            validateSchema(url)
                        } finally {
                            mysql.stop()
                        }
                    }
                }
            }
        }
    }) {
    companion object {
        private const val DATABASE = "datagsm"
        private const val USERNAME = "root"
        private const val PASSWORD = "root"
        private const val MYSQL_PORT = 3306
        private const val ENTITY_PACKAGE = "team.themoment.datagsm.common.domain"
    }
}
