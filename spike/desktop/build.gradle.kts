// M2.1 spike: the code viewer prototype (throwaway, ADR 0022).
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.compose)
    alias(libs.plugins.compose.compiler)
}

kotlin {
    jvmToolchain(libs.versions.java.get().toInt())
}

dependencies {
    implementation(libs.compose.desktop)
    implementation(libs.compose.material3)
    implementation(libs.kotlinx.coroutines.swing)
    implementation(libs.highlights)
    implementation(libs.markdown.renderer.m3)
    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnitPlatform()
}

compose.desktop {
    application {
        // Modes: ./gradlew :desktop:run --args="--measure" | "--measure --no-vsync" | "--copytest" | "--bench" | "--snapshots"
        mainClass = "spike.viewer.MainKt"
    }
}

// Writes the generated sample codebase into src/main/resources/sample (committed).
tasks.register<JavaExec>("generateSample") {
    group = "spike"
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass = "spike.viewer.tools.GenerateSampleKt"
    args(layout.projectDirectory.dir("src/main/resources/sample").asFile.absolutePath)
}
