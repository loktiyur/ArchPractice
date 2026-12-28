// M2.2 spike backend: Spring Boot 4.2.1 on JDK 25 (throwaway, ADR 0022).
plugins {
    java
    alias(libs.plugins.spring.boot)
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(libs.versions.java.get())
    }
}

dependencies {
    // Boot's BOM through Gradle's native platform support (no io.spring.dependency-management plugin).
    implementation(platform(libs.spring.boot.dependencies))
    implementation(libs.spring.boot.starter.webmvc)
    implementation(libs.spring.boot.starter.actuator)
    testImplementation(libs.spring.boot.starter.test)
}

tasks.test {
    useJUnitPlatform()
}

tasks.bootJar {
    archiveFileName = "backend.jar"
}
