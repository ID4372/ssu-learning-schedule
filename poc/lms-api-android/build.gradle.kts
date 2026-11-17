plugins {
    id("com.android.application") version "8.13.0"
    id("org.jetbrains.kotlin.android") version "2.4.0"
}

kotlin {
    compilerOptions {
        // Android Java 컴파일 타깃(17)과 Kotlin 바이트코드 타깃을 일치시킨다.
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

android {
    namespace = "poc.ssu.lms"
    compileSdk = 36

    defaultConfig {
        applicationId = "poc.ssu.lms"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "0.1"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    // 실서비스 코드와 분리된 Android AAR 의존성 해석 및 컴파일 검증 전용.
    implementation("io.github.chlwhdtn03:lms:1.6.13")
}
