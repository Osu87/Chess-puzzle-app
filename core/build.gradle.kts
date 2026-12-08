import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Plain Kotlin/JVM library: chess logic, Glicko-2, puzzle picking and statistics.
// No Android dependencies, so its tests run on the PC without an emulator.
plugins {
    `java-library`
    alias(libs.plugins.kotlin.jvm)
    // JSON for the progress export (core.backup) and the pack index (core.packs).
    alias(libs.plugins.kotlin.serialization)
}

java {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_11
        // Compile against the Java 11 API, not the newer JDK that runs Gradle. Otherwise calls such
        // as list.removeFirst() or list.reversed() silently bind to Java 21 methods, which pass the
        // tests here and then crash on Android versions that don't have them.
        freeCompilerArgs.add("-Xjdk-release=11")
    }
}

dependencies {
    // Chess rules: legal moves, check, mate, promotion. Exposed to :app.
    api(libs.chesslib)
    // Pure Kotlin, built for Java 8, so it runs on Android 8.0. Only used inside :core.
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.kotlin.test.junit5)
    testImplementation(platform(libs.junit5.bom))
    testImplementation(libs.junit5.jupiter)
    testRuntimeOnly(libs.junit5.platform.launcher)
}

tasks.test {
    useJUnitPlatform()
}
