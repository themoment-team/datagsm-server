package team.themoment.datagsm.common.global.migration

import io.kotest.core.annotation.EnabledIf
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import jakarta.persistence.Entity
import org.flywaydb.core.Flyway
import org.hibernate.boot.MetadataSources
import org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy
import org.hibernate.boot.registry.StandardServiceRegistryBuilder
import org.springframework.boot.hibernate.SpringImplicitNamingStrategy
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider
import org.springframework.core.type.filter.AnnotationTypeFilter
import org.testcontainers.containers.GenericContainer
import org.testcontainers.containers.wait.strategy.Wait
import org.testcontainers.utility.DockerImageName
import team.themoment.datagsm.common.global.support.DockerAvailableCondition
import java.time.Duration

/**
 * 빈 MySQL에 마이그레이션을 모두 적용한 뒤 Hibernate `validate`를 돌려, 배포 때 처음 드러날 오류를 PR에서 잡는다.
 * SQL 오류, 같은 버전 번호의 중복, 이름 규칙을 어겨 조용히 무시되는 파일, 엔티티의 테이블·컬럼이 없거나 타입이 다른 경우를 검사한다.
 *
 * 잡지 못하는 경우:
 * - enum 값, 길이, NULL 여부의 차이. Hibernate `validate`는 테이블·컬럼 존재와 타입까지만 비교한다.
 * - 이미 적용된 번호보다 작은 번호의 추가. 빈 DB에서는 순서대로 모두 적용되고, 운영에서는 기동할 때 Flyway 검증이 실패한다.
 *
 * Testcontainers로 MySQL을 띄우므로 Docker가 필요하다.
 * stage는 MySQL 8.0 컨테이너, prod는 RDS MySQL 8.4를 쓰므로 두 버전 모두 확인한다. RDS 엔진 버전을 올리면 [IMAGES]도 함께 바꾼다.
 */
@EnabledIf(DockerAvailableCondition::class)
class FlywayMigrationTest :
    DescribeSpec({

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
        fun validateSchema(url: String) {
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
            sources.buildMetadata().buildSessionFactory().close()
        }

        describe("Flyway 마이그레이션은") {
            IMAGES.forEach { image ->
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
                            val planned = flyway.info().pending().size

                            // When
                            val result = flyway.migrate()

                            // Then
                            planned shouldBeGreaterThan 0
                            result.success shouldBe true
                            result.migrationsExecuted shouldBe planned
                            // stage·prod는 V1을 baseline으로 건너뛰고 checksum도 비교하지 않아, V1을 고쳐도 운영 DB에는 반영되지 않는다
                            flyway
                                .info()
                                .applied()
                                .first { it.version?.version == "1" }
                                .checksum shouldBe V1_CHECKSUM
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
        private val IMAGES = listOf("mysql:8.0", "mysql:8.4")
        private const val DATABASE = "datagsm"
        private const val USERNAME = "root"
        private const val PASSWORD = "root"
        private const val MYSQL_PORT = 3306
        private const val ENTITY_PACKAGE = "team.themoment.datagsm.common.domain"
        private const val V1_CHECKSUM = 1664473846
    }
}
