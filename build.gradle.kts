
plugins {
    java
    id("org.springframework.boot") version "4.1.1"
    id("io.spring.dependency-management") version "1.1.7"
    jacoco
}

group = "com.supportai"
version = "0.0.1-SNAPSHOT"
description = "ai-support-platform"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

repositories {
    mavenCentral()
}

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.boot:spring-boot-starter-flyway")
    implementation("org.springframework.boot:spring-boot-starter-security")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-webmvc")

    implementation("org.springframework.boot:spring-boot-starter-security-oauth2-resource-server")

    implementation("org.flywaydb:flyway-database-postgresql")

    runtimeOnly("org.postgresql:postgresql")

    testImplementation("org.springframework.boot:spring-boot-starter-actuator-test")
    testImplementation("org.springframework.boot:spring-boot-starter-data-jpa-test")
    testImplementation("org.springframework.boot:spring-boot-starter-flyway-test")
    testImplementation("org.springframework.boot:spring-boot-starter-security-test")
    testImplementation("org.springframework.boot:spring-boot-starter-validation-test")
    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")

    testRuntimeOnly("org.junit.platform:junit-platform-launcher")

    implementation("org.springframework.boot:spring-boot-starter-mail")
    implementation("com.resend:resend-java:4.30.0")

    implementation(platform("software.amazon.awssdk:bom:2.29.52"))
    implementation("software.amazon.awssdk:s3")
}

tasks.withType<Test> {
    useJUnitPlatform()

    systemProperty("user.timezone", "Asia/Kolkata")

    // Pass the test database password to the test worker.
    environment("TEST_DB_PASSWORD", System.getenv("TEST_DB_PASSWORD"))
    systemProperty("TEST_DB_PASSWORD", System.getenv("TEST_DB_PASSWORD"))

    // Conditionally forward DB_APP_PASSWORD for database authentication verification test
    if (System.getenv("DB_APP_PASSWORD") != null) {
        environment("DB_APP_PASSWORD", System.getenv("DB_APP_PASSWORD"))
    }
}

tasks.named<org.springframework.boot.gradle.tasks.run.BootRun>("bootRun") {
    jvmArgs("-Duser.timezone=UTC")
    systemProperty("spring.profiles.active", System.getProperty("spring.profiles.active", "dev"))
}

tasks.register<JavaExec>("flywayInfo") {
    group = "migration"
    description = "Inspects Flyway migration status against the target database without executing DDL."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.supportai.migration.FlywayMigrationRunner")
    args("info")
    environment(System.getenv())
}

tasks.register<JavaExec>("flywayValidate") {
    group = "migration"
    description = "Validates applied migrations against classpath migration scripts without executing DDL."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.supportai.migration.FlywayMigrationRunner")
    args("validate")
    environment(System.getenv())
}

tasks.register<JavaExec>("flywayMigrate") {
    group = "migration"
    description = "Executes pending Flyway migrations out-of-band against the target database."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.supportai.migration.FlywayMigrationRunner")
    args("migrate")
    environment(System.getenv())
}

// JaCoCo code coverage configuration.
jacoco {
    toolVersion = "0.8.14"
}

// Generate coverage reports after running tests.
tasks.test {
    finalizedBy(tasks.jacocoTestReport)
}

tasks.jacocoTestReport {
    dependsOn(tasks.test)

    reports {
        html.required = true
        xml.required = true
        csv.required = false
    }
}

// Run the test suite before regenerating the README.
val testTask = tasks.named<Test>("test")

// Generates the auto-managed section of README.md.
tasks.register("updateReadme") {
    dependsOn(testTask)
    group = "documentation"
    description = "Updates project structure, dependencies, API mappings and test reports."

    doLast {
        val projectDir = layout.projectDirectory.asFile
        val readme = projectDir.resolve("README.md")
        val sourceDir = projectDir.resolve("src/main/java")
        val buildFile = projectDir.resolve("build.gradle.kts")

        val startMarker = "<!-- AUTO:START -->"
        val endMarker = "<!-- AUTO:END -->"

        require(readme.exists()) {
            "README.md does not exist in the project root."
        }

        require(sourceDir.exists()) {
            "Java source directory was not found."
        }

        // Find Java source files.
        val javaFiles = sourceDir.walkTopDown()
            .filter { it.isFile && it.extension == "java" }
            .sortedBy { it.path }
            .toList()

        val sourceFiles = javaFiles.map {
            it.relativeTo(projectDir).path.replace("\\", "/")
        }

        // Read simple dependency declarations from Gradle.
        val dependencyLines = buildFile.readLines()
            .filter { line ->
                val declaration = line.trim()
                listOf(
                    "implementation(",
                    "runtimeOnly(",
                    "compileOnly(",
                    "annotationProcessor(",
                    "testImplementation(",
                    "testRuntimeOnly("
                ).any { declaration.startsWith(it) }
            }
            .map { "- `${it.trim()}`" }
            .ifEmpty { listOf("- No dependencies detected.") }

        // Discover common Spring MVC endpoint mappings.
        // This scanner supports simple literal paths, not every Java annotation form.
        val endpointLines = javaFiles.flatMap { file ->
            val content = file.readText()

            if (!Regex("@(?:RestController|Controller)\\b")
                    .containsMatchIn(content)
            ) {
                return@flatMap emptyList<String>()
            }

            // Read a simple class-level base path.
            val classDeclarationIndex =
                Regex("\\bpublic\\s+class\\s+\\w+")
                    .find(content)?.range?.first ?: content.length

            val classHeader = content.substring(0, classDeclarationIndex)

            val basePath = Regex(
                "@RequestMapping\\s*\\(\\s*(?:value\\s*=\\s*|path\\s*=\\s*)?\"([^\"]*)\""
            ).find(classHeader)?.groupValues?.get(1) ?: ""

            // Find method-level HTTP mapping annotations.
            val mappingPattern = Regex(
                "@(GetMapping|PostMapping|PutMapping|PatchMapping|DeleteMapping)\\b(?:\\s*\\(\\s*(?:value\\s*=\\s*|path\\s*=\\s*)?\"([^\"]*)\"[^)]*\\))?"
            )

            mappingPattern.findAll(content).map { match ->
                val annotation = match.groupValues[1]
                val methodPath = match.groupValues[2]

                val method = when (annotation) {
                    "GetMapping" -> "GET"
                    "PostMapping" -> "POST"
                    "PutMapping" -> "PUT"
                    "PatchMapping" -> "PATCH"
                    "DeleteMapping" -> "DELETE"
                    else -> "UNKNOWN"
                }

                val fullPath = when {
                    basePath.isBlank() -> methodPath
                    methodPath.isBlank() -> basePath
                    else -> basePath.trimEnd('/') +
                        "/" + methodPath.trimStart('/')
                }

                "- `$method` `$fullPath` | `${file.nameWithoutExtension}`"
            }.toList()
        }.distinct().sorted()
            .ifEmpty {
                listOf("- No simple endpoint mappings detected.")
            }

        // Read available JUnit XML test reports.
        // These counts describe existing reports, not necessarily a fresh run.
        val testReportDir = projectDir.resolve("build/test-results/test")

        val testSummary = if (!testReportDir.exists()) {
            "No test reports available. Run `./gradlew test`."
        } else {
            val reportFiles = testReportDir
                .listFiles { file ->
                    file.isFile &&
                        file.name.startsWith("TEST-") &&
                        file.extension == "xml"
                }
                ?.toList()
                .orEmpty()

            var total = 0
            var failures = 0
            var errors = 0
            var skipped = 0

            reportFiles.forEach { report ->
                // Parse test XML using the JDK's XML parser.
                // Prevent XML external-entity access.
                val factory =
                    javax.xml.parsers.DocumentBuilderFactory.newInstance()

                factory.setFeature(
                    "http://apache.org/xml/features/disallow-doctype-decl",
                    true
                )

                factory.setFeature(
                    "http://xml.org/sax/features/external-general-entities",
                    false
                )

                factory.setFeature(
                    "http://xml.org/sax/features/external-parameter-entities",
                    false
                )

                val root = factory.newDocumentBuilder()
                    .parse(report)
                    .documentElement

                total += root.getAttribute("tests").toIntOrNull() ?: 0
                failures += root.getAttribute("failures").toIntOrNull() ?: 0
                errors += root.getAttribute("errors").toIntOrNull() ?: 0
                skipped += root.getAttribute("skipped").toIntOrNull() ?: 0
            }

            if (reportFiles.isEmpty()) {
                "No test report files found. Run the Gradle test task."
            } else {
                "**Available test report totals:** $total tests, " +
                    "$failures failures, $errors errors, $skipped skipped. " +
                    "These counts do not establish whether the latest test run passed."
            }
        }

        val endpointsStartMarker = "<!-- AUTO_ENDPOINTS:START -->"
        val endpointsEndMarker = "<!-- AUTO_ENDPOINTS:END -->"

        var currentText = readme.readText()
        val nl = if (currentText.contains("\r\n")) "\r\n" else "\n"

        // If dedicated endpoint markers exist, inject endpoints there.
        val hasEndpointMarkers = currentText.contains(endpointsStartMarker) &&
            currentText.contains(endpointsEndMarker)

        if (hasEndpointMarkers) {
            val epStart = currentText.indexOf(endpointsStartMarker) + endpointsStartMarker.length
            val epEnd = currentText.indexOf(endpointsEndMarker)
            require(epEnd > epStart) {
                "README.md has invalid AUTO_ENDPOINTS markers order."
            }
            val endpointsContent = nl + endpointLines.joinToString(nl) + nl
            currentText = currentText.substring(0, epStart) + endpointsContent + currentText.substring(epEnd)
        }

        // Generate the managed README section for AUTO:START / AUTO:END.
        val generated = buildString {
            append(nl)
            append("<details>").append(nl)
            append("<summary>Click to view Java Source Structure (${sourceFiles.size} source files)</summary>").append(nl)
            append(nl)
            sourceFiles.forEach { append("- `$it`").append(nl) }
            append(nl)
            append("</details>").append(nl)
            append(nl)
            append("<details>").append(nl)
            append("<summary>Click to view Gradle Dependencies</summary>").append(nl)
            append(nl)
            dependencyLines.forEach { append(it).append(nl) }
            append(nl)
            append("</details>")

            if (!hasEndpointMarkers) {
                append(nl).append(nl)
                append("### Discovered API Endpoints").append(nl).append(nl)
                endpointLines.forEach { append(it).append(nl) }
                append(nl)
                append("### Test Results").append(nl).append(nl)
                append(testSummary)
            }
        }.trimEnd()

        val startIndex = currentText.indexOf(startMarker)
        val endIndex = currentText.indexOf(endMarker)

        require(startIndex >= 0 && endIndex > startIndex) {
            "README.md must contain AUTO:START followed by AUTO:END."
        }

        // Preserve every part of the README outside the managed markers.
        val contentStart = startIndex + startMarker.length

        val updated = currentText.substring(0, contentStart) +
            nl + generated + nl +
            currentText.substring(endIndex)

        val original = readme.readText()
        if (updated != original) {
            readme.writeText(updated)
            println("README.md updated successfully.")
        } else {
            println("README.md is already up to date.")
        }
    }
}
