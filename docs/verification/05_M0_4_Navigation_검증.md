# M0.4 — Android Navigation 및 기본 화면 뼈대 검증

검증일: 2026-11-19 (KST). 대상: [Issue #11](https://github.com/ID4372/ssu-learning-schedule/issues/11).

## 사전 점검과 작업 경계

- Worktree: `C:/Users/SAMSUNG/orca/workspaces/ssu-learning-schedule/M0-4-Android-Navigatio`
- 브랜치: `ID4372/M0-4-Android-Navigatio`
- 시작 HEAD: `ef22258354baa25b8f8dc66b46cb4c90e55e4888` (M0.3 병합 완료).
- `git fetch origin main` 후 `origin/main`과 HEAD가 일치했다. 시작 시 미커밋 변경은 없었다.
- IA, User Flow, 화면설계서 README 및 S01~S08, 아키텍처, 모듈별 구현 설계, 코딩 표준, Issue #11 본문을 검토했다. Issue 댓글은 0건이었다.
- 단일 `:app`과 `kr.ac.ssu.learningschedule`을 유지한다. 기존 MainActivity의 Activity·edge-to-edge·테마 구조를 보존하고 콘텐츠만 Navigation으로 연결한다. M0.2 `BootstrapScreen`, 테마와 M0.3 도메인 7개 클래스·기존 단위 테스트는 변경하지 않는다.
- 최초 구현 단계에서는 이 Worktree의 구현과 로컬 검증만 수행했고 Commit·Push·PR 생성·병합을 수행하지 않았다. 후속 사용자 요청에 따라 현재 M0.4 브랜치의 최종 점검·Commit·Push를 진행한다. main·M0.5 및 다른 Worktree 파일·원격 Issue는 수정하지 않으며 PR 생성·병합은 제외한다.

## 생성·수정 파일

소스 경로는 `app/src/main/java/kr/ac/ssu/learningschedule/` 기준이다.

| 파일 | 내용 |
|---|---|
| `gradle/libs.versions.toml` | Navigation 및 계측 테스트 라이브러리 버전·별칭 추가 |
| `app/build.gradle.kts` | Navigation, BuildConfig, AndroidJUnitRunner, Compose UI 테스트 의존성 |
| `app/MainActivity.kt` | 기존 Compose 테마 안에서 `AppNavHost` 호출 |
| `app/navigation/AppDestination.kt` | S01~S08의 내부 route와 주요 탭 목록 |
| `app/navigation/AppNavHost.kt` | 시작점, 디버그 미리보기, 공통 상·하단 탐색, 스택 조정 |
| `app/home/presentation/HomeScreen.kt` | S02 홈 안내·상세 미리보기 |
| `app/settings/presentation/SettingsScreen.kt` | S08 미구현 설정 안내 |
| `feature/account/presentation/login/LoginScreen.kt` | S01 로그인 준비 안내·비활성 로그인·미리보기 진입 |
| `feature/timetable/presentation/timetable/TimetableScreen.kt` | S03 미조회 안내·수업 상세 미리보기 |
| `feature/timetable/presentation/detail/ClassDetailScreen.kt` | S04 수업 데이터 없음·LMS 연결 불가 안내 |
| `feature/learning/presentation/list/LearningListScreen.kt` | S05 미조회 안내·학습 상세 미리보기 |
| `feature/learning/presentation/detail/LearningDetailScreen.kt` | S06 항목 데이터 없음·LMS 연결 불가 안내 |
| `feature/notice/presentation/list/NoticeListScreen.kt` | S07 공지 조회·필터·정렬·연결 준비 안내 |
| `core/ui/PreparationContent.kt` | 공유하는 스크롤 가능 준비 상태 레이아웃 |
| `app/src/androidTest/java/kr/ac/ssu/learningschedule/app/navigation/AppNavigationTest.kt` | 실제 화면 이벤트와 Navigation 스택을 확인하는 UI 테스트 6건 |
| `docs/verification/05_M0_4_Navigation_검증.md` | 이 검증 기록 |

홈·설정은 확정된 `app/home/presentation`, `app/settings/presentation` 배치를 따른다. Feature UI는 콜백만 받고 `app/navigation`이나 NavController를 역참조하지 않는다. 반복되는 준비 레이아웃만 `core/ui`에서 공유한다.

## 라이브러리와 진입 계약

- `androidx.navigation:navigation-compose:2.9.5`, 계측 테스트용 `navigation-testing:2.9.5`를 고정한다. 기존 AGP 8.11.1 / Gradle 8.13 / Kotlin 2.2.21 / Compose BOM 2025.06.01을 유지한다.
- [공식 Navigation 릴리스 기록](https://developer.android.com/jetpack/androidx/releases/navigation#2.9.5)을 확인했다. 2.9 계열에서 singleTop 수명주기 및 predictive back 수정이 포함된 패치 버전을 선택했다. 최신 버전을 적용하기 위해 기존 빌드 도구를 변경하지 않는다.
- 계측 테스트: AndroidX runner 1.6.2, ext-junit 1.2.1, Compose UI test-junit4/test-manifest는 기존 BOM으로 관리한다.

| 화면 | 내부 route | 현재 진입·복귀 계약 |
|---|---|---|
| S01 로그인 | `login` | 항상 최초 목적지. 인증 기능 없음. Debug에서 명시적 미리보기 버튼 → S02 |
| S02 홈 | `home` | 미리보기 시작·하단 홈 탭. 상세 미리보기 → S04/S06, 설정 → S08 |
| S03 시간표 | `timetable` | 하단 시간표 탭. 수업 상세 미리보기 → S04 |
| S04 수업 상세 | `class-detail` | S02/S03의 미리보기 버튼. 뒤로 → 실제 진입 화면 |
| S05 학습 일정 | `learning` | 하단 학습 일정 탭. 학습 상세 미리보기 → S06 |
| S06 학습 항목 상세 | `learning-detail` | S02/S05의 미리보기 버튼. 뒤로 → 실제 진입 화면 |
| S07 학교 공지 | `notice` | 하단 학교 공지 탭. 실제 공지·외부 링크 없음 |
| S08 설정 | `settings` | 미리보기 화면의 상단 설정. 뒤로 → 실제 진입 화면 |

현재 상세 진입은 데이터 없는 화면 미리보기 계약이다. 저장소 기술 식별자가 검증되지 않아 임의 ID·도메인 객체·사용자 정보를 route 인자로 전달하지 않는다. 실제 항목 인자와 사용자·학기 범위 검증은 해당 데이터 연동 단계에서 확정한다. 외부 딥링크·Intent 진입·S09는 구현하지 않는다.

미리보기는 인증 성공 콜백·세션·사용자·선택 학기를 생성하지 않는다. S01을 스택에 유지하고 S02~S08에 항상 ‘화면 이동 미리보기 · 미인증 · 데이터 미조회’와 ‘미리보기 종료’를 표시한다. 종료는 S01까지 스택을 제거하며 로그아웃으로 표현하지 않는다. Release에서는 `BuildConfig.DEBUG`가 false이므로 버튼과 S02~S08 목적지 등록을 모두 제외한다. 실제 인증 후 앱 그래프는 M1.1에서 연결해야 한다.

하단 탐색은 `popUpTo(home)`와 `launchSingleTop`을 공통 적용한다. 스택은 S01 → S02 → 현재 탭 → 상세로 한정하며, 탭 전환 시 이전 탭·상세를 제거한다. 홈 재선택은 홈을 중복 추가하지 않는다. 저장할 조회 상태가 아직 없으므로 탭별 `saveState/restoreState`는 적용하지 않는다. Navigation 자체의 저장 상태 복원은 유지한다. 상세와 설정의 상단 뒤로 및 시스템 뒤로는 직전 진입 화면으로 돌아간다. 탭의 시스템 뒤로는 홈, 홈에서는 S01로 복귀한다.

## 기존 구현 단계의 로컬 검증 결과

기존 로컬 Temurin JDK 17.0.21+9 설치를 `JAVA_HOME`으로 참조하고, SDK는 기존 `C:/Users/SAMSUNG/AppData/Local/Android/Sdk`를 사용했다. 환경변수는 실행 프로세스에만 설정했다. SDK 위치를 적은 `local.properties`와 `.local/` 로그·스크린샷·보조 스크립트는 Git 제외 파일이며 다른 Worktree 파일은 수정하지 않았다.

최종 통합 실행 명령:

```powershell
./gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:lintDebug :app:connectedDebugAndroidTest --console=plain
```

**BUILD SUCCESSFUL in 2m 41s**, 82 tasks 중 25 executed / 57 up-to-date. 이후 import 순서 정리까지 반영해 단위 테스트·빌드·Lint·런타임 의존성 확인을 `--offline`으로 실행했고 **BUILD SUCCESSFUL in 26s**, 55 tasks 중 8 executed / 47 up-to-date였다. 해결된 Compose UI 1.8.3 / Material3 1.3.2는 기존 조합을 유지하며 Navigation Compose는 2.9.5다.

| 검증 | 결과 |
|---|---|
| 최초 실행 S01 | **통과**. 초기 route `login`, 로그인 버튼 비활성, 홈 탭 미노출. 실제 MainActivity 데이터 초기화 후 기동에서도 로그인 화면 확인 |
| Debug 미리보기 주요 이동 | **통과**. S01 → S02, S02·S03·S05·S07 탭 이동. 미인증·미조회 배너 확인 |
| S03 → S04 → S03 | **통과**. 실제 UI 이벤트, 상단 뒤로 및 스택 확인 |
| S05 → S06 → S05 | **통과**. 실제 UI 이벤트와 시스템 뒤로 키 확인 |
| 홈 → S04/S06 → 홈 | **통과**. 진입 출처로 상단/시스템 뒤로 복귀 |
| 탭 중복 누적 방지 | **통과**. 탭 반복 순회·동일 탭 재선택·상세에서 탭 전환 후 스택이 현재 탭 → 홈 → 로그인 순서인지 확인 |
| S08 설정 | **통과**. 공지 → 설정 → 공지 복귀. 설정·로그아웃 준비 상태 확인 |
| 미리보기 종료 | **통과**. S01까지 스택 제거, 재진입 시 홈, 홈의 시스템 뒤로 → S01 |
| 미구현 기능 상태 | **통과**. 기능 준비 중/로그인 후 이용 가능/데이터 미조회, 상세의 LMS 연결 불가 안내. 가짜 데이터·정상 0건 표시 없음 |
| 미리보기 비활성 구성 | **통과**. Debug 계측에서 `isPreviewEnabled=false`일 때 버튼 및 S02~S08 그래프 노드 없음. 실제 Release APK 빌드·설치는 **미검증** |
| Navigation 저장 상태 복원 | **통과**. `StateRestorationTester`로 S06 복원 후 배너 유지 및 S05 복귀. 실제 OS 프로세스 종료 복원은 **미검증** |
| `:app:testDebugUnitTest` | **통과**. 기존 도메인 테스트 11건, 실패 0·오류 0·skip 0 |
| `:app:assembleDebug` | **통과**. APK 생성·에뮬레이터 설치 성공 |
| `:app:lintDebug` | **통과**. 오류 0·경고 10. suppression/baseline 추가 없음 |
| `:app:connectedDebugAndroidTest` | **통과**. UI 테스트 6건, 실패 0·오류 0·skip 0 |
| 에뮬레이터 실제 설치·전환 | **통과**. 아래 수동 검증 참조 |
| `git diff --check` | **통과**. 신규 파일 별도 공백·충돌 표시 검사 및 기능 패키지 의존성 수동 검토 |

UI 테스트 6건은 최초 진입, 미리보기 비활성 경로 차단, 반복 탭/스택, 상세의 상단·시스템 뒤로, 설정/종료/재진입, 저장 상태 복원을 검증한다. AndroidJUnitRunner와 Navigation TestNavHostController를 사용하되 테스트용 사용자·세션·과목은 생성하지 않는다. JVM 테스트에 Android Navigation 모조 구현을 추가하지 않았다.

첫 계측 컴파일은 별도 의존성을 선언하지 않은 `Espresso.pressBack` 참조 때문에 실패했다. 실제 시스템 뒤로 키를 `Instrumentation.sendKeyDownUpSync`로 보내도록 수정한 뒤 최종 6건을 모두 실행·통과했다. 초기 라이브러리 검토 단계의 2.9.0 빌드 결과를 최종 버전 검증 결과로 사용하지 않았다.

Lint 경고는 AGP 1건, Compose BOM·Activity·Navigation Compose/Testing·AndroidX runner/ext-junit 갱신 권고 6건, Kotlin/Compose plugin 갱신 권고 2건, 기존 `DataExtractionRules` 1건이다. 기존 빌드 조합을 일괄 갱신하거나 경고를 숨기지 않았다. 개인정보 저장 도입 시 백업·기기 이전 제외 정책 검증은 기존 M0.2/M0.3 인계대로 필요하다. 최초 패키징의 `libandroidx.graphics.path.so` strip 불가 메시지는 원본 라이브러리 패키징으로 처리됐고 설치·실행에 실패하지 않았다.

## 에뮬레이터 직접 검증 및 증거

- 기존 `Pixel_8_Pro` AVD를 headless로 기동했다. Android 16 / API 36 / `sdk_gphone64_x86_64`, 시리얼 `emulator-5554`.
- `adb install -r app/build/outputs/apk/debug/app-debug.apk` → **Success**. 테스트 앱의 데이터 초기화 후 `.app.MainActivity`를 런처 진입점으로 직접 기동했다.
- `am start -W` → **Status: ok**, COLD, TotalTime 2017ms / WaitTime 2024ms. 성능 수용 기준을 위한 측정은 아니다.
- UI XML의 실제 문자열·좌표를 확인해 S01 → S02 → S03 → S04 → 상단 뒤로 → S03 → S05 → S06 → 시스템 뒤로 → S05 → S07 → S08 → 상단 뒤로 → S07 → 미리보기 종료 → S01을 확인했다.
- S01·S02·S04·S06·S08 스크린샷과 화면별 UI XML을 로컬에 저장했다. 라이트 모드 S01·S02 및 상세·설정의 화면 배치, 상태 안내와 시스템 바/하단 메뉴 간 겹침 여부를 확인했다. 크래시 버퍼에는 출력이 없었다.
- 이 직접 검증은 실제 MainActivity에서 수행했고, UI 테스트의 테스트 호스트 실행 결과와 구분한다. 다크 모드·실기기·다른 API/화면 크기는 이번 단계에서 실행하지 않았다.

재현 자료(모두 Git 제외):

- `.local/logs/verification-final.log`: 최종 4개 Gradle 검사 및 UI 6건 결과.
- `.local/logs/final-offline.log`: 최종 단위 테스트·빌드·Lint 및 런타임 의존성 트리.
- `.local/logs/ui-tests.log`: 수정 전 계측 컴파일 실패 원인.
- `.local/logs/manual-S*.xml`, `.local/logs/manual-S*.png`: 직접 화면 전환·배치 확인 자료.
- `app/build/reports/tests/testDebugUnitTest/index.html`: JVM 11건.
- `app/build/reports/androidTests/connected/debug/index.html`: UI 6건.
- `app/build/outputs/androidTest-results/connected/debug/TEST-Pixel_8_Pro(AVD) - 16-_app-.xml`: 계측 실행 결과.
- `app/build/reports/lint-results-debug.html`, `lint-results-debug.xml`: Lint 결과.
- `app/build/outputs/apk/debug/app-debug.apk`: 설치 검증한 APK.

## Commit·Push 준비 단계의 최종 점검 (2026-11-19 KST)

이 절은 기존 구현 단계에서 실행한 검사와 이번 정리 과정에서 새로 수행한 검사를 구분한다. 이번에는 Kotlin·Gradle 구현을 변경하지 않고 검증 문서만 보완했다.

### 이번에 새로 수행한 확인

- 현재 Worktree·브랜치·HEAD·상태·신규/수정 파일을 확인했다. 커밋 전 HEAD는 `ef22258354baa25b8f8dc66b46cb4c90e55e4888`, 브랜치는 `ID4372/M0-4-Android-Navigatio`다. 기존 M0.4 변경 외에 추가된 작업 파일은 없었다.
- Gradle diff와 버전 카탈로그를 대조했다. Navigation Compose/Testing 2.9.5, 단일 `:app`, namespace/applicationId, SDK·JVM 17·desugaring·AGP·Wrapper·Kotlin·Compose BOM의 기존 설정을 유지한다.
- S01~S08 route, `startDestination=login`, `BuildConfig.DEBUG && isPreviewEnabled`, nullable 미리보기 콜백, `launchSingleTop`, `popUpTo(home)`, 상세/설정의 `popBackStack`과 미리보기 종료를 소스에서 재확인했다. 인증 세션이나 계정·학사 데이터 생성 코드는 없다.
- **새 실행:** `./gradlew.bat :app:generateReleaseBuildConfig --offline --console=plain` → **BUILD SUCCESSFUL in 2s**, 1 task executed. 생성된 `app/build/generated/source/buildConfig/release/kr/ac/ssu/learningschedule/BuildConfig.java`의 `DEBUG=false`, `BUILD_TYPE="release"`를 확인했다. 소스의 이중 조건에 따라 Release에는 미리보기 버튼과 S02~S08 그래프를 등록하지 않는다. 이는 빌드 설정 생성 및 소스 검토이며 **Release APK 빌드·설치·실행 검증은 아니다**.
- 기존 단위 테스트 XML, UI 테스트 XML/HTML, Gradle 실행 로그 및 Lint XML의 수치와 문서 내용을 다시 대조했다. 이번 정리 과정에서는 `testDebugUnitTest`, `assembleDebug`, `lintDebug`, `connectedDebugAndroidTest` 및 수동 화면 전환을 **재실행하지 않았다**. 앞 절의 성공 결과는 기존 실제 실행 결과다.
- **새 검사 통과:** `git diff --check`, M0.4 파일만 명시적으로 스테이징한 후 `git diff --cached --check`, 스테이징 목록·diff·개인정보/인증정보·산출물 포함 여부를 확인했다. 예상 목록과 스테이징 목록이 일치하며 앞의 생성·수정 파일 표의 16개 파일만 포함한다. 인증정보 의심 패턴 검색에서도 일치 항목이 없었고 소스·문서 수동 검토에서 개인 데이터나 가짜 학사정보가 없음을 확인했다.
- 새 실행 로그 `.local/logs/review-release-buildconfig.log`와 생성 BuildConfig는 Git 제외 상태다. 로컬 SDK/JDK 설정·APK·빌드 결과·PoC·다른 Worktree 파일은 커밋 대상에서 제외한다.

### Lint 10건의 발생 위치와 M0.3 대비 증가 원인

이번에 재확인한 **기존 최종 Lint XML** 기준이다. 파일·행은 현재 M0.4 소스 위치다.

| 종류 | 대상 | 발생 위치 | M0.3 대비 |
|---|---|---|---|
| `AndroidGradlePluginVersion` | AGP 8.11.1 갱신 권고 | `gradle/libs.versions.toml:2` | 기존 1건 |
| `GradleDependency` | Compose BOM 2025.06.01 갱신 권고 | `gradle/libs.versions.toml:4` | 기존 1건 |
| `GradleDependency` | Activity Compose 1.10.1 갱신 권고 | `gradle/libs.versions.toml:5` | 기존 1건 |
| `GradleDependency` | Navigation Compose 2.9.5 갱신 권고 | `gradle/libs.versions.toml:8` | **추가 1건** |
| `GradleDependency` | Navigation Testing 2.9.5 갱신 권고 | `gradle/libs.versions.toml:8` | **추가 1건** |
| `GradleDependency` | AndroidX test runner 1.6.2 갱신 권고 | `gradle/libs.versions.toml:9` | **추가 1건** |
| `GradleDependency` | AndroidX test ext-junit 1.2.1 갱신 권고 | `gradle/libs.versions.toml:10` | **추가 1건** |
| `NewerVersionAvailable` | Kotlin Android plugin 2.2.21 갱신 권고 | `gradle/libs.versions.toml:3` | 기존 1건 |
| `NewerVersionAvailable` | Kotlin Compose plugin 2.2.21 갱신 권고 | `gradle/libs.versions.toml:3` | 기존 1건 |
| `DataExtractionRules` | 백업·기기 이전 규칙 안내 | `app/src/main/AndroidManifest.xml:5` | 기존 1건 |

[M0.3 검증 기록 3.3절](./04_M0_3_도메인_모델_검증.md#33-lint-경고-건수-비교-m02-7건--m03-6건)의 6건이 유지되고, 이번에 추가한 Navigation 2종·계측 테스트 2종 의존성의 갱신 권고가 4건 늘어 **총 10건**이다. Navigation 두 라이브러리가 같은 버전 선언 행을 가리키므로 8행에서 2건이며 Kotlin 두 플러그인도 같은 이유로 3행에서 2건이다. M0.2의 7건과 혼동하지 않는다. M0.3에서 보고되지 않았던 Wrapper 버전 갱신 경고는 이번 최종 XML에도 없다. 경고 억제·baseline·관련 없는 라이브러리 일괄 업그레이드는 적용하지 않았다.

### UI 테스트 6건의 실행 방식과 기존 결과 재확인

기존 `:app:connectedDebugAndroidTest`는 AndroidJUnitRunner가 API 36 `Pixel_8_Pro` 에뮬레이터에 Debug 앱과 테스트 APK를 설치하고 AndroidJUnit4 테스트를 실행한 결과다. `createComposeRule`의 테스트 Activity에서 실제 `AppNavHost`를 구성한다. 5건은 `TestNavHostController`와 `ComposeNavigator`로 route·스택을 확인하고, 복원 테스트 1건은 기본 `rememberNavController`와 `StateRestorationTester`를 사용한다. Compose 노드 클릭, 상단 뒤로 클릭, 계측 시스템 뒤로 키를 사용하며 OS predictive back 제스처 테스트는 아니다. 런처 MainActivity의 직접 검증은 앞 절에 별도로 기록했다.

| 테스트 메서드 | 검증 내용 | 기존 결과 |
|---|---|---|
| `firstLaunchShowsLoginWithoutWorkingAuthentication` | S01 기본 진입·로그인 비활성·미리보기 표시 | 통과 |
| `previewDisabledOmitsEntryAndNonLoginDestinations` | 미리보기 비활성 시 버튼·S02~S08 경로 없음 | 통과 |
| `repeatedTabsAndLeavingDetailDoNotAccumulateDestinations` | 반복/동일 탭 선택과 상세 이탈 후 스택 | 통과 |
| `detailUpAndSystemBackReturnToTheirActualOrigins` | S03/S05/홈에서 상세 진입 후 원 화면 복귀 | 통과 |
| `settingsReturnsToOriginAndPreviewExitClearsTheStack` | 설정 복귀·미리보기 종료·재진입·홈 뒤로 | 통과 |
| `savedPreviewNavigationRestoresDetailAndBackContext` | Compose 저장 상태 복원·미인증 배너·진입 화면 복귀 | 통과 |

실행 명령은 기존 통합 명령의 `:app:connectedDebugAndroidTest`이며, 개별 재현 명령은 `./gradlew.bat :app:connectedDebugAndroidTest --console=plain`이다. 기존 XML은 **tests=6, failures=0, errors=0, skipped=0**이고 기존 통합 로그는 **BUILD SUCCESSFUL in 2m 41s**다. 이번에는 이를 재대조했으며 새 UI 테스트 실행으로 기재하지 않는다.

## 실제 기능 미구현 범위와 M0.5 인계

- 실제 로그인·로그아웃·세션 복원·인증 만료·학기 전환·동기화·Repository·UseCase·ViewModel·Room·DataStore·LMS-API·공지 REST·외부 브라우저 연결은 구현하지 않았다.
- 계정 입력도 받지 않는다. 실제 사용자 학사정보·가짜 과목·가짜 학습 항목·성공 시각은 없다. 모든 화면은 기능 준비/로그인 필요/미조회 상태이며 정상 0건이나 조회 성공으로 표현하지 않는다.
- S09 Android 홈 화면 위젯과 표시 설정은 범위 밖이다. 관심 공지 분야 저장 설정을 추가하지 않았다.
- M0.5에서는 JVM 검사(`:app:testDebugUnitTest`), APK 빌드(`:app:assembleDebug`), Lint(`:app:lintDebug`), 에뮬레이터 계측 검사(`:app:connectedDebugAndroidTest`)를 CI 환경에 연결한다. 기존 PoC CI와 Android 앱 검사를 구분한다.
- 실제 인증 구현 시 미리보기 상태를 인증 유효성으로 재사용하지 말고, 인증/사용자/선택 학기 검증 후 실제 그래프를 연결해야 한다. 상세 ID·사용자 격리·딥링크 검증은 데이터 저장소 계약과 함께 추가한다.
- 저장 상태 테스트는 Compose `StateRestorationTester` 범위다. 실제 OS 프로세스 강제 종료 후 복원, predictive back 제스처, 실기기 및 API 24~35 실행, 화면 회전·가로 모드·확대 글꼴·접근성 서비스는 별도 검증이 필요하다.
- ktlint/detekt 및 새로운 CI는 이번 범위에서 설치·구성하지 않는다. `git diff --check`와 수동 스타일 검토를 자동 포매터 통과로 표현하지 않는다.
