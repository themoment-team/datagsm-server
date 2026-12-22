plugins {
    id(plugin.Plugins.KOTLIN_SPRING)
    id(plugin.Plugins.KOTLIN_JPA)
    id(plugin.Plugins.KSP)
}

dependencyManagement {
    imports {
        mavenBom(dependency.Dependencies.SPRING_BOOT_BOM)
    }
}

dependencies {
    // Jakarta EE
    api(dependency.Dependencies.JAKARTA_PERSISTENCE_API)
    api(dependency.Dependencies.JAKARTA_TRANSACTION_API)
    api(dependency.Dependencies.JAKARTA_VALIDATION_API)

    // Spring Boot
    api(dependency.Dependencies.SPRING_WEB)
    api(dependency.Dependencies.SPRING_SECURITY)
    api(dependency.Dependencies.SPRING_VALIDATION)
    api(dependency.Dependencies.SPRING_ASPECTJ)
    api(dependency.Dependencies.SPRING_RETRY)
    api(dependency.Dependencies.SPRING_THYMELEAF)

    // Spring Data
    api(dependency.Dependencies.SPRING_DATA_JPA)
    api(dependency.Dependencies.SPRING_DATA_REDIS)

    // Spring Security
    api(dependency.Dependencies.SPRING_SECURITY_CORE)

    // Spring Cloud
    api(dependency.Dependencies.SPRING_OPENFEIGN)

    // Rate Limiting
    api(dependency.Dependencies.BUCKET4J_CORE)
    api(dependency.Dependencies.BUCKET4J_REDIS)

    // Hibernate
    api(dependency.Dependencies.HIBERNATE)

    // QueryDSL
    api(dependency.Dependencies.QUERY_DSL)
    ksp(dependency.Dependencies.QUERY_DSL_PROCESSOR)

    // KMP Export
    ksp(project(":datagsm-ksp-processor"))

    // Database
    api(dependency.Dependencies.MYSQL_CONNECTOR)
    api(dependency.Dependencies.SPRING_FLYWAY)
    api(dependency.Dependencies.FLYWAY_MYSQL)

    // Custom Libraries
    api(dependency.Dependencies.THE_MOMENT_THE_SDK)
    api(dependency.Dependencies.QUERY_DSL_JSON_EXTENSION)

    // Logging / AWS CloudWatch
    api(dependency.Dependencies.AWS_CLOUDWATCH_LOGS)

    // Kotlin
    api(dependency.Dependencies.KOTLIN_REFLECT)
    api(dependency.Dependencies.KOTLIN_COROUTINES)
    api(dependency.Dependencies.JACKSON_KOTLIN)

    // Jackson
    api(dependency.Dependencies.JACKSON_DATABIND)

    // Apache HttpClient
    api(dependency.Dependencies.HTTPCLIENT5)

    // Testing
    testImplementation(dependency.Dependencies.KOTLIN_JUNIT5)
    testImplementation(dependency.Dependencies.KOTEST_ASSERTIONS)
    testImplementation(dependency.Dependencies.KOTEST_RUNNER)
    testImplementation(dependency.Dependencies.KOTEST_FRAMEWORK)
    testImplementation(dependency.Dependencies.MOCKK)
    testImplementation(dependency.Dependencies.TESTCONTAINERS)
    testRuntimeOnly(dependency.Dependencies.JUNIT_PLATFORM_LAUNCHER)
}

tasks.withType<Test> {
    useJUnitPlatform()
}

kotlin {
    compilerOptions {
        freeCompilerArgs.addAll("-Xjsr305=strict")
    }
}

ksp {
    arg("sdkOutputDir", "${layout.buildDirectory.get().asFile}/generated/sdk-export/main/kotlin")
    arg("tsOutputDir", "${layout.buildDirectory.get().asFile}/generated/sdk-export/main/ts")
}

// sdkOutputDir/tsOutputDir are plain processor arguments, so Gradle does not know the
// generated directory is a task output: it stays UP-TO-DATE when the directory is missing,
// and a build cache hit restores only the declared outputs. Both cases let datagsm-shared
// compile with zero sources and publish an empty artifact without failing. Declaring the
// directory as an output makes staleness and cache restoration correct.
// `tasks.named` is not usable here — KSP registers kspKotlin after this block is evaluated.
tasks.matching { it.name == "kspKotlin" }.configureEach {
    outputs.dir(layout.buildDirectory.dir("generated/sdk-export"))
}
