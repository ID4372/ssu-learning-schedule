# M0.2 — Android 프로젝트 초기화·로컬 검증

검증일: 2026-11-19 (KST). 대상: [Issue #9](https://github.com/ID4372/ssu-learning-schedule/issues/9), 상위 [M0 #2](https://github.com/ID4372/ssu-learning-schedule/issues/2).

## 작업 전 상태와 보존

- 작업 폴더: `C:/Users/SAMSUNG/orca/workspaces/ssu-learning-schedule/m0-2-android-bootstrap`
- 브랜치: `ID4372/m0-2-android-bootstrap`
- 기준 HEAD: `542d54ebf554618f3c54985682db1744ddef478b`
- 시작 시 `git status --short` 출력 없음. 기존 미커밋 변경 없음.
- 지정된 요구사항·아키텍처·모듈별 구현 설계·코딩 표준·로드맵·M0.1 인계와 Issue #9 본문/댓글을 확인했다. Issue 댓글은 0건이었다.
- 다른 Worktree·main·기존 `poc/`·`.github/` CI·확정 요구사항/설계는 변경하지 않았다. 초기 로컬 구현·검증 단계에서는 Commit·Push·PR 생성·병합·Issue 변경을 수행하지 않았다. 후속 사용자 지시에 따라 현재 M0.2 브랜치의 커밋·Push를 준비하며 PR 생성·병합·Issue 변경은 제외한다.

## 구현 파일

| 파일/디렉터리 | 내용 |
|---|---|
| `.gitignore`, `.gitattributes` | 로컬 SDK/JDK·캐시·빌드·서명/환경 파일 제외, Wrapper/소스 줄바꿈 기준 |
| `settings.gradle.kts` | Google/Maven Central 저장소, 단일 `:app` |
| `build.gradle.kts`, `gradle.properties` | 루트 플러그인, AndroidX·UTF-8·Kotlin 스타일 |
| `gradle/libs.versions.toml` | AGP/Kotlin/Compose/Activity 버전 및 별칭 |
| `gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.jar`, `gradle/wrapper/gradle-wrapper.properties` | 공식 Gradle 8.13으로 생성한 Wrapper, 배포 ZIP SHA-256 고정 |
| `app/build.gradle.kts` | SDK·JDK/JVM 타깃·Compose·Material3 설정 |
| `app/src/main/AndroidManifest.xml` | Application·launcher Activity 등록 |
| `app/src/main/java/kr/ac/ssu/learningschedule/app/SsuScheduleApplication.kt` | 최소 Application 진입점 |
| 같은 패키지의 `MainActivity.kt`, `BootstrapScreen.kt` | edge-to-edge, 시스템 inset 적용, 스크롤 가능한 초기 Compose 화면·Preview |
| 같은 패키지의 `theme/Theme.kt` | 시스템 라이트/다크 테마·기본 Typography |
| `app/src/main/res/values/strings.xml`, `values/themes.xml`, `values-night/themes.xml`, `drawable/ic_launcher.xml` | 한국어 문자열·플랫폼 테마·벡터 아이콘 |
| `README.md`, `docs/implementation/android-build-environment.md`, 이 문서 | 실행 안내·버전 근거·통합 경계·실제 검증 결과 |

로컬 전용 산출물은 Git 제외 상태다: `local.properties`, `.local/jdk17/`, `.local/jdk17.zip`, `.local/wrapper-bootstrap/`, `.local/logs/`, `.gradle/`, `app/build/` 및 루트 `build/`. JDK는 Worktree 내부에 설치했으며 시스템 전역 JAVA_HOME/PATH는 변경하지 않았다. SDK는 기존 설치를 사용했다.

## 확정 버전

| 도구 | 버전 |
|---|---|
| AGP / Gradle | 8.11.1 / 8.13 |
| Kotlin / Compose Compiler plugin | 2.2.21 / 2.2.21 |
| Compose BOM | 2025.06.01 |
| 실제 해결된 UI·Foundation / Material3 | 1.8.3 / 1.3.2 |
| Activity Compose | 1.10.1 |
| JDK | Temurin 17.0.21+9 |
| Java/Kotlin JVM 타깃·툴체인 | 모두 17 |
| compileSdk / targetSdk / minSdk | 36 / 36 / 24 |
| Build Tools | 35.0.0 |

선택 근거와 공식 호환성 링크는 [빌드 환경 안내](../implementation/android-build-environment.md)에 기록했다. M0.1의 JVM LMS PoC가 요구하는 JDK 21을 Android 요구사항으로 전용하지 않았다. `gradlew --version`의 내장 Kotlin 2.0.21은 Gradle Kotlin DSL 버전이며 앱의 Kotlin plugin 2.2.21과 구분한다.

Wrapper JAR SHA-256: `81a82aaea5abcc8ff68b3dfcb58b3c3c429378efd98e7433460610fecd7ae45f`.
배포 ZIP SHA-256: `20f1b1176237254a6fc204d8434196fa11a4cfb387567519c61556e8710aed7881`.
두 값 모두 `services.gradle.org/distributions/`의 해당 `.sha256` 응답과 대조했다.

## 실제 검증 결과

명령은 저장소 루트의 PowerShell에서 `JAVA_HOME`을 설치한 JDK 17 경로로 설정한 뒤 실행했다. SDK 위치는 Git 제외 `local.properties`에 지정했다.

| 검증 | 실제 결과 |
|---|---|
| `./gradlew.bat --version` | Gradle 8.13, Launcher/Daemon JVM 17.0.21 확인 |
| `./gradlew.bat assembleDebug --console=plain --stacktrace` | **성공**, `BUILD SUCCESSFUL in 3m 22s`, 35 actionable tasks 모두 실행. Kotlin 컴파일·D8·리소스·APK 패키징 완료 |
| `:app:dependencies --configuration debugRuntimeClasspath` | BOM·UI·Foundation·Material3·Activity·Kotlin 해결 버전 확인, 의존성 `FAILED` 항목 없음 |
| `./gradlew.bat assembleDebug projects :app:dependencies --configuration debugRuntimeClasspath --console=plain --offline` | 최종 **성공**, `BUILD SUCCESSFUL in 13s`, 37 tasks 중 2 실행·35 UP-TO-DATE. 루트 하위 모듈은 `:app` 하나, 해결 실패 없음 |
| `./gradlew.bat :app:lintDebug --rerun-tasks --console=plain` | **성공**, `BUILD SUCCESSFUL in 34s`, 26 actionable tasks 실행, 최종 오류 0·경고 7 |
| `adb -s emulator-5554 install -r app/build/outputs/apk/debug/app-debug.apk` | **Success** |
| `adb -s emulator-5554 shell am start -W -n kr.ac.ssu.learningschedule/.app.MainActivity` | **Status: ok**, LaunchState COLD, Activity 일치. 첫 실행 TotalTime 6188ms·WaitTime 6212ms |
| UI 계층·스크린샷 | 앱명·제목·안내 3개 문자열 일치. 라이트/다크 실제 화면 확인, 잘림·시스템 바 겹침 없음 |
| 다크 모드 프로세스 종료 후 재기동 | **Status: ok**, COLD, TotalTime 3081ms·WaitTime 3116ms. `topResumedActivity` 일치 |
| 크래시 버퍼 | 기동 확인 중 `adb logcat -d -b crash -t 100` 출력 없음 |
| `git diff --check` 및 신규 파일 공백/충돌 표시 검사 | 통과 |
| 변경 파일·민감정보 검토 | 앱/빌드/문서만 변경. 신규 소스·설정의 민감정보 패턴 검색 및 수동 검토에서 계정·비밀번호·토큰·쿠키·개인 학사 원문 없음 |

검증 에뮬레이터: 기존 `Pixel_8_Pro` AVD, Android 16 / API 36, `sdk_gphone64_x86_64`, Google APIs Play Store x86_64 이미지. 이번 작업에서 headless로 기동했다. 학교 로그인·개인 데이터 조회는 실행하지 않았다.

초기 Lint는 로컬 `local.properties`의 `sdk.dir=C:/...`에 대해 `PropertyEscape` 오류가 났다. `sdk.dir=C\:/...`로 수정하고 LF로 저장했다. 일반 재실행은 이전 Lint 결과를 UP-TO-DATE로 재사용했으므로 `--rerun-tasks`로 재검증해 성공했다. 오류를 숨기는 baseline·suppress는 추가하지 않았다.

남은 Lint 경고 7개는 Gradle/AGP 갱신 권고 2, BOM/Activity 갱신 권고 2, Kotlin/Compose plugin 갱신 권고 2, `DataExtractionRules` 1이다. 현재 앱은 저장소를 구현하지 않고 `allowBackup=false`로 구성했다. 후속 개인정보 저장 구현에서 Android 12 이상 기기 이전·백업 제외 규칙을 명시하고 OEM별 동작을 검증해야 한다. 버전 경고만을 없애기 위해 검증 조합을 변경하지 않았다.

첫 assemble에서 `libandroidx.graphics.path.so`를 strip하지 못해 원본으로 패키징한다는 메시지가 있었다. 빌드·설치·기동은 성공했으며 이번 범위에서 NDK는 설치하지 않았다. 크기 최적화·release 네이티브 심볼 처리는 검증하지 않았다.

재현용 로그/화면은 Git 제외 `.local/logs/assembleDebug.log`, `lint-dependencies.log`(초기 Lint 실패 포함), `lint-final.log`, `final-structure-dependencies.log`, `window.xml`, `screen-light.png`, `screen-dark.png`에 남겼다. HTML Lint 보고서는 `app/build/reports/lint-results-debug.html`이다. APK는 `app/build/outputs/apk/debug/app-debug.apk`다.

## M0.3 인계 및 미검증 범위

- 기본 패키지는 `kr.ac.ssu.learningschedule`. `app/` 아래 진입점·초기 화면·테마만 구현했다. M0.3의 `feature/`, `core/domain/model/`과 도메인 7개 클래스·관계는 생성하지 않았다. Repository 계약·저장소·학사 API도 추가하지 않았다.
- 패키지 `app/feature/core`와 Gradle `:app`를 혼동해 새 모듈을 추가하지 않는다. 기본 패키지 차이는 통합 시 import/namespace/Manifest와 함께 조정한다. Gradle 버전·타깃 변경이 겹치면 검증 조합을 보존하고 다시 빌드한다.
- `MainActivity`의 `BootstrapScreen()`은 M0.4 Navigation 연결 지점이다. S01–S09 화면 구현 완료가 아니다.
- 단위/계측 테스트·ktlint·detekt·CI 구성은 **미실행/미구성**이다. 이번 화면에 업무 규칙이 없으므로 구현을 그대로 반복하는 단위 테스트는 추가하지 않았다. 기본 테스트·CI는 M0.5 범위다. 공백/스타일 수동 검토를 포매터 통과로 표현하지 않는다.
- 실기기, API 24–35, 작은 화면/가로·확대 글꼴, 접근성 서비스, release 빌드·서명, macOS/Linux 빌드는 **미검증**이다. 최소 API 24의 실제 지원 보장은 별도 확인이 필요하다.
- 관측한 기동 시간은 각각 약 6.2초/3.1초다. 빌드와 에뮬레이터가 함께 실행된 환경의 관측치이며 요구사항의 지정 기기·캐시 기반 2초 목표 달성을 입증하지 않는다. 정식 성능 측정은 M5.4 범위다.
- LMS Android AAR·인증·Room·DataStore·Glance·WorkManager 및 해당 라이브러리 호환성은 이번 프로젝트에 포함하지 않았으므로 후속 검증이 필요하다.

## PR 검수 준비 시 추가 확인

- 기존 성공 기록을 `.local/logs/assembleDebug.log`, `lint-final.log`, `final-structure-dependencies.log` 및 Lint XML과 대조했다. 이번 정리에서 빌드·기동을 새로 실행한 것으로 기록하지 않는다.
- 현재 core library desugaring은 **미설정**이며 앱 소스에 `java.time` 사용이 없다. API 26부터 제공되는 `LocalDate` 등을 API 24–25에서 사용할 후속 작업에서는 desugaring 활성화와 호환 `desugar_jdk_libs` 의존성 추가가 필요하다. JVM 타깃 17만으로 하위 Android의 API가 보충되지 않는다. API 24/25 실행 검증은 미수행이다.
- `DataExtractionRules` 경고는 Android 12 이상 백업·기기 간 이전 정책을 분리해 명시할 필요가 있다는 뜻이다. 현재 `allowBackup=false`만으로 일부 제조사의 기기 간 이전까지 차단된다고 보장하지 않는다. 신규 개인정보 저장 전 XML 제외 규칙과 OS/제조사별 실제 동작을 검증한다. 이번에는 설정 변경이나 백업·복원 테스트를 수행하지 않았다.
- 공식 출처와 통합 시 조치 사항은 [빌드 환경 안내](../implementation/android-build-environment.md)의 M0.3 통합 경계에 정리했다.

## Issue #9 수용 기준 판정

- **충족:** 단일 앱·Wrapper·호환 버전·Manifest·진입점·Compose/Material3 화면, assembleDebug 성공, 에뮬레이터 앱 진입 및 버전 기록.
- **충족:** 수행한 빌드·Lint·기동 결과와 미실행 테스트/미검증 범위를 구분해 기록.
- **충족:** 코딩 표준·설계 책임 경계 유지, 신규 산출물에 민감정보 없음. 초기 단계의 커밋 보류 이후 후속 지시에 따라 커밋·Push를 진행하며 실제 결과는 Git 이력에서 확인한다.

M0.2의 요청 범위 및 로컬 수용 기준을 충족했다. Issue 체크박스/상태는 변경하지 않았으며 M0 전체·업무 기능·성능 목표 완료를 선언하지 않는다.
