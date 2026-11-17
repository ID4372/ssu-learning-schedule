plugins {
    kotlin("jvm") version "2.4.0"
    application
}

// The published LMS-API JVM artifact contains Java 21 classes (major 65).
// A lower consumer target cannot make that dependency run on Java 17.
require(JavaVersion.current().isCompatibleWith(JavaVersion.VERSION_21)) {
    "LMS-API 1.6.13 JVM PoC requires JDK 21 or newer. Check JAVA_HOME."
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(21)
}

application {
    mainClass = "poc.LiveAccountPocKt"
    applicationName = "ssu-lms-account-poc"
}

dependencies {
    // 공식 LMS-API README에 기재된 Maven Central 배포 버전을 고정한다.
    implementation("io.github.chlwhdtn03:lms:1.6.13")

    testImplementation(kotlin("test-junit5"))
    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.11.4")
}

tasks.test {
    useJUnitPlatform()
    testLogging {
        // Credential-free synthetic tests only; expose the complete load failure.
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
