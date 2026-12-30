plugins {
    java
    id("org.springframework.boot") version "3.4.5"
    id("io.spring.dependency-management") version "1.1.7"
}

group = "com.stay"
version = "0.0.1-SNAPSHOT"

// Docker Engine 29+ rejects the old API version Testcontainers 1.20 speaks; 1.21.4+ negotiates a supported one.
extra["testcontainers.version"] = "1.21.4"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(17)
    }
}

repositories {
    mavenCentral()
}

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    runtimeOnly("org.postgresql:postgresql")
    implementation("org.flywaydb:flyway-core")
    implementation("org.flywaydb:flyway-database-postgresql")
    implementation("org.springframework.boot:spring-boot-starter-security")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("io.jsonwebtoken:jjwt-api:0.12.6")
    runtimeOnly("io.jsonwebtoken:jjwt-impl:0.12.6")
    runtimeOnly("io.jsonwebtoken:jjwt-jackson:0.12.6")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.security:spring-security-test")
    testImplementation("org.springframework.boot:spring-boot-testcontainers")
    testImplementation("org.testcontainers:junit-jupiter")
    testImplementation("org.testcontainers:postgresql")
}

tasks.withType<Test> {
    // Opt-in live smoke test (needs a real sandbox key): LITEAPI_SANDBOX_KEY=... ./gradlew test -PliteapiSmoke
    // It is excluded by tag from the default run so CI stays offline.
    useJUnitPlatform {
        if (project.hasProperty("liteapiSmoke")) includeTags("liteapi-smoke") else excludeTags("liteapi-smoke")
    }
    environment("LITEAPI_SMOKE_KEY", System.getenv("LITEAPI_SANDBOX_KEY") ?: "")
}
