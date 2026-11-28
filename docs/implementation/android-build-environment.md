# Android 빌드·설치 안내

갱신일: **2026-11-28 KST** · 버전 **0.1.11(12)**. 초기 M0.2 실행 결과는 [당시 검증 기록](../verification/03_M0_2_Android_빌드_검증.md), 현재 기능·수용 상태는 [프로젝트 현황](../PROJECT_STATUS.md)을 참고한다.

## 저장소와 고정 도구

저장소 루트가 Android 프로젝트다. 실행 앱 `:app`과 패치한 라이브러리 `:lms-api`를 함께 빌드한다. 후자는 `third_party/lms-api`에 연결한 로컬 Android/Kotlin 라이브러리이며 별도 업무 서브시스템이나 서버가 아니다. `poc/`는 독립 실험 프로젝트다.

| 항목 | 현재 소스의 선언 |
| --- | --- |
| Gradle Wrapper / AGP | 8.13 / 8.11.1 |
| Kotlin / Compose Compiler plugin | 2.4.0 / 2.4.0 |
| Compose BOM / Activity Compose | 2025.06.01 / 1.10.1 |
| KSP / Room | 2.3.11 / 2.8.4 |
| Glance / WorkManager | 1.1.1 / 2.10.1 |
| JDK / Java·Kotlin JVM 타깃 | 17 / 17 |
| compileSdk / targetSdk / minSdk | 36 / 36 / 24 |
| Build Tools | 35.0.0 |
| coreLibraryDesugaring | 활성화, desugar_jdk_libs 2.1.5 |
| 앱 기본 ID / 버전 | kr.ac.ssu.learningschedule / 0.1.11(12) |

버전의 원본은 `gradle/libs.versions.toml`, `app/build.gradle.kts`, `settings.gradle.kts`, `third_party/lms-api/build.gradle.kts`다. 이 표는 프로젝트가 실제 사용하는 고정값이며 상위 도구 전체의 호환성 보증이나 업그레이드 권고가 아니다. 현재 조합은 [PR #102 CI](https://github.com/ID4372/ssu-learning-schedule/actions/runs/46117460835)에서 빌드·검사했다. LMS JVM PoC의 JDK 21 요구와 실제 Android 빌드의 JDK 17을 구분한다.

## 개발 PC 준비

JDK 17과 Android SDK를 설치한다. Android Studio의 Gradle JDK와 터미널 `JAVA_HOME`을 17로 맞춘다. SDK Manager에서 아래 패키지와 라이선스를 준비한다.

```text
platforms;android-36
build-tools;35.0.0
platform-tools
```

에뮬레이터 검증은 `emulator`와 해당 AVD system image도 필요하다. Git 제외 파일 `local.properties`는 각 작업 폴더에 준비한다.

```properties
sdk.dir=C\:/Users/YOUR_USER/AppData/Local/Android/Sdk
```

## 빌드와 검사

저장소 루트의 PowerShell:

```powershell
$env:JAVA_HOME = 'C:/path/to/jdk-17'
.\gradlew.bat :app:testDebugUnitTest :lms-api:testDebugUnitTest :app:assembleDebug :app:assembleQa :app:assembleDebugAndroidTest :app:lintDebug --no-daemon --console=plain
python -m unittest discover -s docs/verification -p test_public_notice_source_check.py -v
```

macOS/Linux에서는 같은 작업에 `./gradlew`를 사용한다. 최초 빌드에는 의존성 다운로드를 위한 네트워크가 필요하다. 이미 의존성이 준비된 환경에서만 `--offline`을 사용한다. APK 생성과 AndroidTest APK 컴파일은 실제 기기 계측 실행과 다르다. 자동 CI의 에뮬레이터 작업은 기본 PR 실행에서 생략되며 수동 `workflow_dispatch`의 `run_emulator=true`로 선택한다.

| 용도 | 작업 | APK / 앱 ID |
| --- | --- | --- |
| 기본 개발 | :app:assembleDebug | app/build/outputs/apk/debug/app-debug.apk · kr.ac.ssu.learningschedule |
| CI 병행 QA | :app:assembleQa | app/build/outputs/apk/qa/app-qa.apk · kr.ac.ssu.learningschedule.qa |
| 로컬 기기 QA | :app:assembleDeviceQa | app/build/outputs/apk/deviceQa/app-deviceQa.apk · kr.ac.ssu.learningschedule.deviceqa |
| 계측 테스트 | :app:assembleDebugAndroidTest | app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk · 일반 시연용 앱이 아님 |

기기 QA 빌드는 `:app:assembleDeviceQa :app:lintDeviceQa`로 검사한다. CI의 임시 debug 키와 로컬의 지속 debug 키는 다를 수 있다. 업데이트 설치는 앱 ID·서명·versionCode를 대조하며, 같은 서명이 확인된 기존 기기 QA 앱은 삭제하지 않고 업데이트한다. 정식 릴리스 서명·Play Store 배포를 완료했다는 뜻은 아니다.

## 설치·기동

새 테스트 기기나 AVD에서 실행한다. 여러 기기가 있으면 `-s SERIAL`을 실제 대상에 맞춰 지정한다.

```powershell
adb devices -l
adb -s emulator-5554 install -r app/build/outputs/apk/deviceQa/app-deviceQa.apk
adb -s emulator-5554 shell am start -W -n kr.ac.ssu.learningschedule.deviceqa/kr.ac.ssu.learningschedule.app.MainActivity
```

확정 로고의 시작 화면 뒤 인증 상태에 따라 로그인 또는 인증된 화면으로 이동한다. 초기 `BootstrapScreen` 안내 화면을 현재 실행 결과로 사용하지 않는다. 학교 비밀번호는 기기에 직접 입력하고 로그·채팅·저장소에 남기지 않는다.

## 현재 통합 경계

- `app/`는 Application·시작 화면·테마·탐색·설정, `feature/`는 account/timetable/learning/notice/widget의 표현·처리·데이터 책임, `core/`는 7개 업무 도메인 모델·Room·DataStore·보안·공통 UI를 담는다. 이들은 앱 내부 패키지다.
- Room 스키마는 **6**이며 5→6은 강좌명·교수 메타데이터 열을 추가한다. 이전 개인 캐시를 삭제하는 방식으로 이전하지 않는다.
- `java.time` 하위 API 지원용 core library desugaring을 이미 설정했다. API 24~25 전체 기기 동작을 실측한 것으로 해석하지 않는다.
- Manifest는 `allowBackup=false`, `fullBackupContent=@xml/m53_backup_rules`, `dataExtractionRules=@xml/m53_data_extraction_rules`를 연결한다. 일반·device-protected·외부를 포함한 9개 저장 영역을 규칙으로 제외하지만, 제조사별 실제 백업·이전·복원 수용은 별도 확인한다.
- 패치한 LMS 라이브러리를 앱이 직접 사용한다. 자체 운영 백엔드는 없으며 학교 시스템과 공지 REST는 외부 의존이다.

APK 출처·해시·업데이트 검사와 남은 기기 수용은 [최신 기기 QA 기록](../verification/Device_QA_0.1.11_2026-11-28.md)에서 확인한다.
