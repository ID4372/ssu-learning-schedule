# Android 빌드 환경 — M0.2

대상: [Issue #9](https://github.com/ID4372/ssu-learning-schedule/issues/9). 저장소 루트가 Android 프로젝트이며 Gradle 모듈은 `:app` 하나다. `poc/`는 독립 검증 프로젝트로 유지한다.

## 고정 버전과 선택 근거

| 항목 | 선택 |
|---|---|
| Gradle Wrapper | 8.13, bin 배포본 SHA-256 고정 |
| Android Gradle Plugin | 8.11.1 |
| Kotlin / Compose Compiler Gradle plugin | 모두 2.2.21 |
| Compose BOM | 2025.06.01 (UI/Foundation 1.8.3, Material3 1.3.2) |
| Activity Compose | 1.10.1 (BOM 관리 대상이 아니므로 별도 고정) |
| JDK / Java·Kotlin JVM 타깃 | 17 / 17, `jvmToolchain(17)` |
| 로컬 검증 JDK | Eclipse Temurin 17.0.21+9, Windows x64 |
| compileSdk / targetSdk | 36 / 36 |
| SDK Build Tools | 35.0.0 |
| minSdk | 24 (Android 7.0), 초기 빌드 기준 |
| namespace / applicationId | `kr.ac.ssu.learningschedule` |

- [AGP 8.11 공식 호환성](https://developer.android.com/build/releases/agp-8-11-0-release-notes): API 36 지원, Gradle 8.13·JDK 17·Build Tools 35.0.0 기준. 해당 계열의 패치 8.11.1을 선택했다.
- [Kotlin Gradle plugin 호환성](https://kotlinlang.org/docs/gradle-configure-project.html): Kotlin 2.2.20–2.2.21은 Gradle 7.6.3–8.14, AGP 7.3.1–8.11.1을 지원한다. 선택 조합이 두 범위에 포함된다.
- [Compose Compiler 설정](https://developer.android.com/develop/ui/compose/compiler) 및 [BOM 안내](https://developer.android.com/develop/ui/compose/bom): Kotlin 2.x에서는 Compiler plugin을 Kotlin과 같은 버전으로 적용한다. BOM은 Compose 라이브러리를 조정하며 Compiler나 Activity 버전을 지정하지 않는다.
- BOM 2025.06.01은 안정 배포본이며 실제 의존성 해결·컴파일로 선택 조합을 검증한다. 최신 버전 추종 대신 현재 초기 화면에 필요한 안정 배포본과 호환성 표의 교집합을 고정했다. 선언 버전의 원본은 `gradle/libs.versions.toml`이다.
- JDK 17은 Android 빌드 도구의 기준으로 선택했다. M0.1 LMS-API **JVM PoC의 JDK 21 최소 요구와 별개**다. 앱에는 LMS 라이브러리를 추가하지 않았다. 후속 Android AAR 통합 시 D8·라이브러리 바이트코드·desugaring·최소 API를 다시 확인한다.
- `minSdk = 24`는 제품의 최종 지원 기기 보장이 아니다. 후속 Glance/Room/WorkManager/LMS 의존성과 테스트 기기로 재검증한다. 요구사항·설계 기준본은 변경하지 않는다.

## 개발 PC 준비

JDK 17과 Android SDK를 설치한다. Android Studio에서는 이 저장소 루트를 열고 **Gradle JDK를 17**로 선택한다. IDE의 JDK 설정과 터미널의 `JAVA_HOME`은 별도다. 시스템 전역 환경을 바꿀 필요는 없다.

SDK Manager에서 다음을 준비하고 SDK 라이선스에 동의한다.

```text
platforms;android-36
build-tools;35.0.0
platform-tools
```

CLI SDK 설치 예시(이미 SDK command-line tools가 설치된 경우):

```powershell
sdkmanager.bat "platforms;android-36" "build-tools;35.0.0" "platform-tools"
sdkmanager.bat --licenses
```

에뮬레이터 검증 시 `emulator`와 해당 AVD의 system image도 필요하다. `local.properties`는 Git 제외 파일로 각 Worktree에서 따로 준비한다.

```properties
sdk.dir=C\:/Users/YOUR_USER/AppData/Local/Android/Sdk
```

PowerShell 빌드:

```powershell
$env:JAVA_HOME = 'C:/path/to/jdk-17'
.\gradlew.bat --version
.\gradlew.bat assembleDebug --console=plain
.\gradlew.bat :app:lintDebug --console=plain
```

macOS/Linux 빌드:

```sh
export JAVA_HOME=/path/to/jdk-17
sh ./gradlew assembleDebug --console=plain
```

별도 Gradle 설치 없이 Wrapper를 사용한다. 최초 실행에는 HTTPS 네트워크가 필요하다. Wrapper JAR와 배포 ZIP은 [Gradle 공식 체크섬](https://gradle.org/release-checksums/)으로 확인할 수 있다.

APK: `app/build/outputs/apk/debug/app-debug.apk`. 디버그 서명 전용이며 배포 키는 포함하지 않는다.

## 설치·기동

새 테스트 기기/AVD를 준비한 뒤 SDK `platform-tools`를 PATH에 추가하거나 `adb`의 전체 경로를 사용한다. 여러 기기가 연결되어 있으면 `-s SERIAL`을 지정한다.

```powershell
adb devices -l
adb -s emulator-5554 install -r app/build/outputs/apk/debug/app-debug.apk
adb -s emulator-5554 shell am start -W -n kr.ac.ssu.learningschedule/.app.MainActivity
```

화면에는 `숭실 학습 일정`, `학습 일정을 한눈에`, 준비 안내가 표시된다. 이는 앱 기동 확인 화면이며 확정 S01–S09 화면의 구현 완료를 뜻하지 않는다.

## M0.3 통합 경계

### minSdk 24와 java.time

현재 `isCoreLibraryDesugaringEnabled`와 `coreLibraryDesugaring` 의존성은 **설정하지 않았다**. 초기 화면에는 `java.time` 사용이 없다. `LocalDate` 등 플랫폼 `java.time`의 기본 지원은 API 26부터이므로, 후속 도메인·시간 계산에서 API 24–25에도 사용하려면 `compileOptions.isCoreLibraryDesugaringEnabled = true`와 호환되는 `com.android.tools:desugar_jdk_libs` 의존성을 함께 추가해야 한다. JDK/JVM 타깃 17만 지정하는 것으로 이 API가 하위 Android에 제공되지는 않는다. 사용하려는 메서드가 desugaring 지원 목록에 있는지 확인하고 API 24/25에서 실행 검증해야 한다. 이번에는 사용하지 않는 의존성을 선행 추가하지 않았다.

근거: [LocalDate API 26](https://developer.android.com/reference/java/time/LocalDate), [API desugaring 설정·지원 범위](https://developer.android.com/studio/write/java8-support).

### 백업 정책 경고

Manifest는 `android:allowBackup="false"`이며 `android:dataExtractionRules`는 없다. `DataExtractionRules` 경고는 빌드 실패가 아니라 Android 12 이상에서 클라우드 백업과 기기 간 이전 규칙을 명시하라는 안내다. 일부 제조사에서는 `allowBackup=false`여도 기기 간 이전이 차단되지 않으므로 모든 데이터 반출을 막았다고 해석하면 안 된다. 개인정보 저장을 구현할 때 새 XML 형식의 `cloud-backup`·`device-transfer` 제외 규칙과 구버전 정책을 검토하고 실제 백업·복원·이전을 검증한다. 이번 작업에서 해당 동작은 검증하지 않았다.

근거: [공식 Auto Backup 안내](https://developer.android.com/identity/data/autobackup), [Android 12 백업·이전 변경](https://developer.android.com/about/versions/12/behavior-changes-12#backup-restore).

### 패키지 연결

현재 Kotlin 루트는 `app/src/main/java/kr/ac/ssu/learningschedule/`이다.

```text
app/                 Application, MainActivity, BootstrapScreen
  theme/             초기 Compose 테마
feature/             M0.3 이후 기능별 패키지 배치 영역 (이번에는 생성하지 않음)
core/domain/model/   M0.3의 7개 공통 모델 배치 영역 (이번에는 생성하지 않음)
```

여기서 `app/feature/core`는 **패키지**이며 별도 Gradle 모듈이 아니다. M0.3에서 기본 패키지를 다르게 준비했다면 위 namespace와 import·manifest의 상대 클래스명을 함께 맞춰 통합한다. 기존 도메인 클래스·관계·Repository 계약을 M0.2에서 선행 확정하지 않는다.

테마는 현재 앱에서만 사용하므로 `app/theme`에 둔다. 공통 UI의 재사용 필요가 확인되면 후속 작업에서 위치를 결정한다. M0.4는 `MainActivity`의 `BootstrapScreen()` 호출 위치에 Navigation을 연결한다. Gradle 설정이 겹치면 이 문서의 버전 조합과 JVM 17 타깃을 기준으로 검토하며 새 모듈·Room·DataStore·WorkManager·LMS 의존성을 무조건 추가하지 않는다.

실행 결과와 미검증 범위는 [M0.2 검증 기록](../verification/03_M0_2_Android_빌드_검증.md)에 남긴다.
