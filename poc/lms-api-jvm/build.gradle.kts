plugins {
    kotlin("jvm") version "2.4.0"
    application
}

// Compile for Java 17 while allowing the build itself to run on an installed
// JDK 17, 21, 23, etc. (no requirement to install a separate JDK 17).
kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(17)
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
}
