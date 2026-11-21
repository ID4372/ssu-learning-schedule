# Android Back 계측 테스트 안정화 검증

## M2.3 포함 최종 통합 검토 — 2026-11-21 KST

검증 기준은 최신 main으로 가져온 `680d09fc67f55ccddb32d4d41ff6105dca3ef4bb`이며 M2.3 병합을 포함한다.
브랜치는 `ID4372/test-android-back-stability`, Worktree는 기존 `main-integration-verify`다.
4개 파일 사본과 해시, 기존 분석 로그 해시를 `.local/back-pr-review/20261121-012839/`에 보존하고
`b84eaf4`에서 fast-forward했다. 실제 병합 충돌은 없었고 테스트 소스 3개는 해시까지 유지됐다.
M2.4 개발 Worktree와 제품 구현은 편집하지 않았다.

최신 main의 변경은 학습 마감 해석·정렬·Room 회귀 영역이며 Back 보조 코드/Navigation과 겹치지 않았다.
기존 `AppNavigationTest`의 assertion 관련 35개 줄을 비교해 동일함을 확인했다.
원래 경로·화면 assertion, 실제 `sendKeyDownUpSync(KEYCODE_BACK)` 입력을 유지하며 직접 pop으로 대체하지 않았다.
환경 실패를 skip하거나 성공할 때까지 자동 재시도하지 않는다.

### 이번 기준의 실제 실행 결과

| 검증 | 통과 | 실패 | 오류 | skip |
|---|---:|---:|---:|---:|
| 대상 2건 각각 단독 | 2 | 0 | 0 | 0 |
| 각 대상 추가 2회 반복 | 4 | 0 | 0 | 0 |
| AppNavigationTest 전체 | 6 | 0 | 0 | 0 |
| 실제 MainActivity 시스템 Back 키 | 1 | 0 | 0 | 0 |
| 실제 MainActivity 제스처 Back | 1 | 0 | 0 | 0 |
| Android 전체 | 77 | 0 | 0 | 1 |
| JVM Debug | 217 | 0 | 0 | 0 |
| JVM Release | 217 | 0 | 0 | 0 |

전체 계측은 78건을 완료했다(341.183초). skip은 기존 opt-in 비활성 상태의
`PublicNoticeSmokeTest.publicCategoriesAndFirstPage` 1건이며 Back 테스트는 skip하지 않았다.
두 대상 메서드는 각각 단독 1회와 추가 2회, Navigation 클래스 및 전체 계측에서도 통과했다.
실제 MainActivity 검증은 기본 NavController의 학습 상세→목록, 홈→로그인을 키/가장자리 제스처로 확인했다.
로그인·로그아웃·학기 전환·상세 복귀 및 M2.3 Room 회귀는 전체 계측에 포함된다.

이전 `b84eaf4`의 JVM 각 205건, Android 76 통과·1 skip과 위 수치는 별도 실행이다.
M2.3의 JVM 12건과 Android Room 1건 증가를 반영했으며 이전 결과를 재사용하거나 합산하지 않았다.

`:app:test :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug`는
**BUILD SUCCESSFUL, 5분 52초, exit 0**이었다. 두 JVM Test task의 UP-TO-DATE를 해제한 로컬
init script 및 `--no-build-cache`로 새 테스트 XML을 생성했다. Debug/계측 APK 모두 빌드·설치에 성공했다.
Lint는 오류/Fatal 0·경고 35건이며 앱/계측/JVM 분석 task가 실행됐다.
동일한 보고서 출력 task의 UP-TO-DATE와 새 분석 실행을 구분했다.

계측에 사용한 APK SHA-256:

- Debug: `455590971B90FF67F263878F808378C2D5BF0D84FEB67916A0A34AF1840570DC`
- 계측: `042383DB580B7376B384E6E5EEEEB99921658176FC47002F0D6C54700A9F2017`

### 환경 ANR과 제품 실패 구분

전용 API 36 / Android 16 / x86_64 Pixel_8_Pro, adb 5046 및 emulator-5592에서 실행했다.
호스트 여유 메모리 2.5GiB를 3회 확인한 뒤 시작했지만 부팅 중 System UI ANR 1건,
Google Play/전화 등 기타 시스템 서비스 ANR 7건을 관찰했다. 이 이벤트는 모두 앱 설치 전이었다.
이 구간에는 계측을 시작하지 않았고 제품 성공·실패 건수로 세지 않았다.
초기 ADB 미등록으로 준비 스크립트가 중단된 기록도 보존했으며 계측 실패로 세지 않는다.

대화상자 XML과 native focus를 확인한 뒤 운영자가 이 전용 guest에서 Google Play 서비스 및 System UI의
`Wait`를 각각 1회 선택했다. 테스트 코드의 자동 닫기/자동 재시도는 없다.
런처 focus 복귀, CPU idle 97%·load 1.8·호스트 여유 메모리 약 1.6GiB의 연속 준비 조건을 확인한 뒤
별도 계측을 시작했다. 계측 전후 포커스와 각 단계의 `am_anr` 이벤트를 비교해
**계측 중 새 ANR 이벤트 0건**을 관찰했다. 부팅 ANR의 근본 원인이 해결됐다는 의미는 아니다.
각 단계는 정해진 횟수로 실행했고 실패 후 성공할 때까지 전체 실행을 반복하지 않았다.
계측 후 자체 guest와 전용 adb만 종료했다. 다른 작업자의 에뮬레이터·ADB·Gradle 프로세스는 종료하지 않았다.

Back 전 `RESUMED`와 `decorView.hasWindowFocus()` 및 `dumpsys -t 2 window`의 실제 입력 포커스를
함께 확인한다. ANR/오류 창·Activity 포커스 미확보·입력 전송 실패·미전환/목적지 timeout을
별도로 진단한다. Back 후에는 UI 스레드의 실제 Navigation 상태를 최대 5초 `waitUntil`로 관찰하고
기존 assertion을 수행한다. 실제 Activity 테스트는 화면 semantics와 도착 화면 assertion을 함께 쓴다.

### 변경 범위와 남은 위험

변경은 아래 4개 파일뿐이며 제품 소스·Room 스키마·Gradle 설정의 작업 diff는 없다.

- `AppNavigationTest.kt`: Activity 참조와 기존 Back 검증에 보조 코드 연결.
- `SystemBackSupport.kt`: lifecycle/실제 포커스 사전 조건, 목적지 제한 시간 대기와 실패 진단.
- `MainActivityBackTest.kt`: 실제 Activity의 시스템 Back 키/제스처 검증.
- 이 문서: 이전 기준과 M2.3 포함 기준의 결과 및 환경 제약 구분.

정상 포커스에서 원래 assertion과 실제 Activity의 키/제스처가 통과해 제품 수정이 필요하다는
증거는 확인되지 않았다. 실제 기기·API 24/25·OEM별 window dump 형식 및 학교 실계정 검증은 미실행이다.
초기 `16cce45` 전체 실행의 공지 UI 간헐 실패 1건은 보존한다. 항목 데이터 준비 대기 누락이 후보이나
직접 원인은 확정하지 않았고 해당 테스트/제품 코드는 수정하지 않았다. 이번 전체 실행의 통과로 해결을 주장하지 않는다.

원시 결과와 집계는 Git 제외 `.local/back-pr-review/m23/`에 보존한다. 주요 파일은
`integration-review.json`, `quality.log`, `jvm-summary.json`, `lint-summary.json`,
각 단계의 `.log/.json/.native-current.log/.window-before/after.txt`, `anr-summary.json`이다.
기존 `.local/back-analysis/analysis.txt`와 `.local/integration-verify/report.txt`도 보존했다.

검증 후 관련 4개 파일만 커밋·push하고 main 대상 PR을 생성하는 범위까지 승인됐다. 병합은 수행하지 않는다.
이 문서를 커밋할 때 원격 PR CI는 아직 시작 전이며 결과는 PR checks와 최종 작업 보고에서 별도로 확인한다.
현행 Android CI는 JVM Debug·두 APK 빌드·Lint를 실행하며 **실제 계측과 JVM Release는 실행하지 않는다**.
로컬 실제 계측 결과를 CI의 계측 APK 빌드와 혼동하지 않는다.

## 보존한 이전 로컬 구현·검증 기록 — 16cce45 / b84eaf4

아래는 이전 작업 당시의 기록이다. 아래의 ‘최종’ 및 Commit/Push 보류 문구는 해당 단계에 한정하며,
현재 통합 기준과 실행 결과·후속 PR 작업 범위는 위 절을 따른다.


2026-11-20~21 KST 로컬 검증. 시작 시 최신 `origin/main`
`16cce45d49948f9e22f161f2c9bdf2fa92f02175` 기준으로 기존 `main-integration-verify` Worktree에서
`ID4372/test-android-back-stability` 브랜치를 생성했다.
기존 `.local/back-analysis/analysis.txt`, `.local/integration-verify/report.txt` 및 분석 로그를 보존한다.
제품 코드·M2.2 Worktree·Room·Repository·인증·Navigation 설계는 변경하지 않는다.
Commit·Push·PR 생성·Issue 종료는 수행하지 않는다.

**판정:** Back 대상 두 검사는 정상 포커스에서 단독·반복·클래스·전체 실행 모두 통과했다.
최종 `b84eaf4` 전체 계측은 76 통과·0 실패·1 skip이다. 초기 `16cce45` 전체 실행의
별도 공지 UI 실패 1건은 삭제하지 않으며, 해당 간헐성은 이번 변경으로 해결하지 않았다.
JVM Debug/Release 각각 205건 통과, Debug/계측 APK 빌드 성공, Lint 오류 0·경고 35건이다.
System UI 부팅 ANR 2회는 환경 이상으로 별도 보존하며 해결됐다고 주장하지 않는다.

### 검증 도중 최신 main 기준선 반영

첫 Android 검증 후 원격 main이 M2.2 병합 커밋 `b84eaf4f807abb4520a23445196e5bc060483fac`로
진행했다. 이 새 기준선의 Back 테스트/Navigation 파일에는 겹치는 변경이 없었다.
Back 수정 파일 3개 해시와 작업 diff를 보존한 뒤 같은 브랜치만 fast-forward했다.
새 커밋·merge commit을 생성하지 않았고 M2.2 Worktree나 제품 구현을 직접 편집하지 않았다.
main 대비 제품 코드·Room 스키마·Gradle 설정의 작업 diff는 없다.
M2.2 기준선에는 기존보다 JVM 10건 및 Android 계측 10건이 추가되어 있다.
이번 실제 MainActivity 테스트 1건을 더한 최종 계측 대상은 77건이다.

이전 기준의 추가 JVM/빌드/Lint 재실행은 자체 실행만 취소하고 부분 로그를
`.local/back-stability/final-gradle.log`에 보존했다. 이를 완료된 새 품질 게이트로 집계하지 않는다.
최종 기준은 `b84eaf4`이며, 이전 `16cce45` 계측 결과와 최신 기준 재검증을 아래에서 구분한다.
원격 M2.2 문서가 20번을 사용하므로 이 문서를 21번의 별도 파일로 옮겼다.

### 변경 전 증거와 판단 범위

이전 main 전체 계측은 66건 중 63 통과·2 실패·1 skip이었다. JVM Debug/Release는 각각
195 통과, Debug 및 계측 APK 빌드 성공, Lint 오류 0·경고 35였다. 아래 기존 기록을
이번 변경 후 신규 실행 결과로 합산하지 않는다.

| 기존 실패 메서드 (`AppNavigationTest`) | 기존 위치 | 기대 / 실제 |
|---|---|---|
| `detailUpAndSystemBackReturnToTheirActualOrigins` | 94행, 공통 assertion 164행 | `learning` / `learning-detail` |
| `settingsReturnsToOriginAndPreviewExitClearsTheStack` | 119행, 공통 assertion 164행 | `login` / `home` |

두 메서드는 main 집중 재실행 및 병합 전 `7c85e47`에서도 재현됐다. 추가 분석에서는
테스트 Activity가 `mFocusedApp`이어도 `mCurrentFocus`가 System UI ANR 대화상자인 상태를 확인했다.
그 상태의 동일 두 테스트는 실패했고, 자체 guest의 대화상자를 명시적으로 처리한 후 같은 APK와
동일 assertion으로 두 번씩 총 4회 통과했다. 과거 모든 실패 시점의 포커스를 소급 확정하지 않는다.
단순 `waitForIdle` 부족이나 제품 Back 결함을 확정 원인으로 보지 않는다.

### 변경 파일과 동작

- `app/src/androidTest/java/kr/ac/ssu/learningschedule/app/navigation/AppNavigationTest.kt`:
  기존 `createComposeRule()`와 같은 ComponentActivity 기반의 명시적 Android rule로 Activity를 참조한다.
  세 시스템 Back 호출에 기대 목적지를 전달한다. 원래 `assertEquals`·화면 검사·기대 경로·직접 pop을
  검사하던 별도 테스트는 유지한다. 시스템 Back을 `popBackStack()`으로 대체하지 않는다.
- 같은 디렉터리의 `SystemBackSupport.kt`: Back 전 Activity lifecycle `RESUMED`, 실제
  `decorView.hasWindowFocus()` 및 native `mCurrentFocus`를 함께 검사한다. `dumpsys -t 2 window`로
  제한된 시간 안에 진단하며 전체 출력 대신 현재 포커스 한 줄만 유지한다.
  ANR/시스템 오류 창을 닫거나 환경 실패를 skip·자동 retry로 바꾸지 않는다.
- 같은 디렉터리의 `MainActivityBackTest.kt`: 실제 `MainActivity`와 기본 NavController의 미인증
  미리보기에서 학습 상세 → 학습 목록, 홈 → 로그인 시스템 Back과 도착 화면을 검사한다.
  기본 실행은 native Back 키다. 명시적 `backGesture=true` 실행만 gesture navigation 설정을 확인한 뒤
  실제 화면 가장자리 swipe를 전송한다. 실제 계정·학교 로그인·학습 API 호출은 하지 않는다.
- 이 검증 문서: 변경 전후 수치, 환경 실패, 실행 범위 및 남은 제약을 구분한다.

### 포커스와 목적지 동기화

Back 전 시스템 ANR/오류 대화상자를 우선 검사한다. Activity가 `RESUMED`이고 window focus를
가질 때까지 최대 5초 기다린 뒤 native focus가 앱 패키지에 속하는지 다시 확인한다.
`RESUMED`만으로 native 입력의 전달 대상을 판단하지 않는다. 포커스 진단을 얻지 못하면
검증 불가로 실패하며 무시하지 않는다.

기존 `Instrumentation.sendKeyDownUpSync(KEYCODE_BACK)` 입력을 유지한다. 이후 최대 5초의
`waitUntil`로 기대 목적지 도달을 기다린다. `AppNavigationTest`는 `runOnUiThread`에서 실제
`NavController.currentDestination.route`를 읽는다. `MainActivityBackTest`는 private controller를
침범하지 않고 실제 도착 화면의 semantics를 관찰한다. 그 뒤 기존 경로 assertion/화면 검사를 수행한다.
완료 후에도 lifecycle/native focus를 재검사한다. 고정 `Thread.sleep()`은 추가하지 않는다.

| 진단 분류 | 의미 |
|---|---|
| `ENVIRONMENT_SYSTEM_ANR` | native 현재 포커스가 ANR 대화상자 |
| `ENVIRONMENT_SYSTEM_ERROR_DIALOG` | Application Error 등 이름을 식별한 시스템 오류 창 |
| `ENVIRONMENT_ACTIVITY_NOT_RESUMED` | Activity가 Back을 받을 lifecycle 상태가 아님 |
| `ENVIRONMENT_ACTIVITY_WINDOW_FOCUS` | Activity 또는 native window focus 미확보, 분류되지 않은 다른 창 포함 |
| `ENVIRONMENT_DIAGNOSTICS_UNAVAILABLE` | native focus 진단 형식/실행을 확인하지 못함 |
| `SYSTEM_BACK_DELIVERY_FAILED` | 실제 입력 전송이 예외로 실패 |
| `SYSTEM_BACK_NO_TRANSITION` | 정상 포커스에서 제한 시간 동안 출발 목적지에 머묾 |
| `SYSTEM_BACK_ACTIVITY_EXITED` | 정상 출발 이후 Activity가 예상치 않게 종료 중이거나 종료됨 |
| `NAVIGATION_DESTINATION_TIMEOUT` | 제한 시간 내 기대 목적지 확인 실패, 실제 경로 포함 |

메시지와 `SystemBackTest` logcat에 기대/실제 목적지, Activity 상태·포커스, native focus를 남긴다.
정상 포커스에서의 미전환은 제품 Back 경로의 추가 조사 대상이며 이 분류만으로 제품 결함을
확정하지 않는다. 실제 앱에서도 올바른 입력 이후 잘못된 스택/이동이 재현되면 제품 수정이 필요하다.

`waitForIdle`은 Compose 안정화이며 외부 입력과 기대 목적지 도달의 계약은 아니다.
[공식 Compose 동기화 안내](https://developer.android.com/develop/ui/compose/testing/synchronization)의
외부 비동기 조건에 대한 `waitUntil` 권고를 따른다. 최신 문서의 신규 alpha API는 도입하지 않는다.
현재 Compose ui-test 1.8.3 / Navigation 2.9.5 / Activity 1.10.1을 유지한다.

### 최종 b84eaf4 기준 로컬 계측 결과

동일한 최종 APK에서 다음 순서로 실행했다. 실패 후 성공할 때까지 반복하는 방식이 아니라
미리 정한 단독 실행과 각 메서드 추가 2회 반복이다. 두 대상은 각 3회 단독 계열 실행에 더해
클래스 전체 및 Android 전체에서도 통과했다. 단계별 건수에는 같은 메서드의 재실행이 포함된다.

| 단계 | 통과 | 실패 | 오류 | skip | 근거 (`.local/back-stability/latest/`) |
|---|---:|---:|---:|---:|---|
| 실패 메서드 각각 단독 | 2 | 0 | 0 | 0 | `single-detail/settings.json` |
| 각 메서드 추가 2회 반복 | 4 | 0 | 0 | 0 | `repeat-detail/settings-1/2.json` |
| AppNavigationTest 전체 | 6 | 0 | 0 | 0 | `navigation-class.json` |
| 실제 MainActivity 시스템 Back 키 | 1 | 0 | 0 | 0 | `main-activity-key.json` |
| 실제 MainActivity 제스처 Back | 1 | 0 | 0 | 0 | `main-activity-gesture.json`, `navigation_mode=2` |
| 로그인·로그아웃·학기 전환·상세 복귀 | 15 | 0 | 0 | 0 | `account-semester-detail.json` |
| Android 전체 | 76 | 0 | 0 | 1 | `android-full.json`, 77건 완료, 461.648초 |

skip은 기존 `PublicNoticeSmokeTest.publicCategoriesAndFirstPage`의 실접속 opt-in 비활성화다.
Back 테스트를 skip하지 않았다. 최종 전체 실행에서 초기 공지 실패 메서드도 통과했으나
이 결과가 초기 실패를 취소하거나 간헐성의 해결을 뜻하지 않는다.

API 36 / Android 16 / x86_64 Pixel_8_Pro, 전용 adb 5045와 자체 emulator-5590을 사용했다.
최종 실행 전후 window/exit-info 및 `am_anr` 이벤트 표본에서 새 System UI ANR은 관찰되지 않았다.
최종 Back 로그의 `RESUMED`, window focus 및 기대 목적지 도달도 확인했다.
검증 후 자체 guest/전용 adb만 종료했다. 다른 작업자의 emulator/ADB/Gradle 프로세스는 종료하지 않았다.
에뮬레이터 시간이 UTC이므로 logcat 시각과 호스트 `.start/.end.txt`의 KST를 구분한다.

설치한 APK SHA-256 (`apk-hashes-tested.json`):

- Debug: `EE3F4891A00D67DB7FC9119C39FFCE434036B79B71418B54D4EF9CCBB78F4631`
- 계측: `6552BC8190A73899448D84C3AED98EC8C3316DBD870549D60EB9AFE0F97E0797`

최종 품질 게이트에서 생성된 APK 해시도 설치본과 동일하다. APK 빌드 성공과 실제 계측 77건의
실행 결과를 각각 확인했으며 CI에서 계측 APK만 빌드하는 작업을 실제 실행으로 세지 않았다.

### 최종 JVM 및 빌드 검증

JVM Debug 205 통과·0 실패·0 오류·0 skip, Release 205 통과·0 실패·0 오류·0 skip이다.
`:app:testDebugUnitTest`와 `:app:testReleaseUnitTest`가 실제 실행됐고 XML 생성 시각도 확인했다.
로컬 init script에서 Gradle `Test` task의 `outputs.upToDateWhen { false }`를 설정하고
`--no-build-cache`를 사용했다. 제품/Gradle 저장소 설정은 수정하지 않았다.

```powershell
.\gradlew.bat -I .local/back-stability/latest/force-jvm-tests.gradle `
  :app:test :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug `
  --no-build-cache --no-daemon --max-workers=1 --console=plain
```

Debug/계측 APK는 최신 기준에서 먼저 빌드·설치해 테스트했다(`build-apks.log`, 3분 50초;
최종 보조 코드 검토 후 계측 APK 재빌드 `build-test-reviewed.log`, 58초).
마지막 품질 게이트에서도 두 assemble task의 성공 상태와 APK 해시를 다시 확인했다.
새 계측 실행은 재빌드된 동일 테스트 APK를 사용했다.

최종 품질 게이트는 `BUILD SUCCESSFUL in 6m 46s`, exit 0이었다(`quality.log`,
2026-11-21 00:59:37~01:06:25 KST). `lintAnalyzeDebug`, `lintAnalyzeDebugAndroidTest`,
`lintAnalyzeDebugUnitTest`가 실행됐고 `lintDebug`가 성공했다. Lint XML 집계는 오류/Fatal 0,
경고 35건이다. 기존 통합 검증 경고 수와 같으며 이번 범위에서 경고 수정을 하지 않았다.
보고서 출력 task는 동일 결과라 UP-TO-DATE였음을 구분한다.
원시 XML은 `app/build/test-results/testDebugUnitTest/`, `testReleaseUnitTest/`,
`app/build/reports/lint-results-debug.xml`, 집계는 `latest/jvm-summary.json`,
`latest/lint-summary.json`에 있다.

### 초기 16cce45 기준 로컬 검증 기록

아래 표는 초기 `16cce45`에서 이번 수정 후 실제로 실행한 결과다. 이전 성공 기록을 이번 실행으로 재사용하지 않는다.

| 단계 | 통과 | 실패 | 오류 | skip | 근거 |
|---|---:|---:|---:|---:|---|
| 실패 메서드 각각 단독 | 2 | 0 | 0 | 0 | `single-detail/settings` |
| 각 메서드 추가 2회 반복 | 4 | 0 | 0 | 0 | `repeat-detail/settings-1/2` |
| AppNavigationTest 전체 | 6 | 0 | 0 | 0 | `navigation-class` (52.117초) |
| 실제 MainActivity 키 / 제스처 | 2 | 0 | 0 | 0 | 각 1건, 12.214초 / 14.793초 |
| 로그인·로그아웃·학기·상세 회귀 | 15 | 0 | 0 | 0 | `account-semester-detail` (188.345초) |
| Android 전체 | 65 | 1 | 0 | 1 | `android-full`, 신규 실제 Activity 테스트 포함 |
| 추가 JVM/품질 실행 | 완료 집계 안 함 | 완료 집계 안 함 | — | — | 기준선 진행으로 자체 실행 취소, 원래 195개 기록과 구분 |

계측 APK 빌드와 실제 계측 실행을 구분한다. 실제 실행은 지정한 자체 guest에서
`am instrument -w -r`로 수행하고 runner의 개별 terminal status를 합산한다.
ADB exit 0 또는 `INSTRUMENTATION_CODE=-1`만으로 테스트 성공을 판정하지 않는다.
환경 이상 시도와 정상 반복을 별도 기록하며 실패 기록은 지우지 않는다.

원시 로그는 Git 제외 `.local/back-stability/`에만 둔다. 기존 adb 서버·다른 작업자의 guest/Gradle은
종료하거나 재시작하지 않는다. 자체 emulator 5588/5589 및 전용 adb 서버 5044만 사용한다.

#### 환경 보호 장치의 별도 진단

정상 단독 검사 이후 자체 guest의 알림창을 명시적으로 열어 입력 포커스를 가렸다.
`focus-obstruction.log`는 1건 실패, 오류/skip 0이며 정상 제품 통과 수에 합산하지 않는다.
로그에는 `ENVIRONMENT_ACTIVITY_WINDOW_FOCUS`, `resumed=true`, `focused=false`,
`mCurrentFocus=NotificationShade`가 남았다. 해당 프로세스에는 `SYSTEM_BACK_SEND`가 없어
실제 Back 입력 전에 환경 이상을 거부한 것을 확인했다. 진단 후 자체 알림창만 정리했다.
테스트 코드가 오류 창을 닫거나 재시도한 것은 아니다.

정상 단독·반복 6회 통과 뒤 자체 guest를 재부팅한 두 번째 OS 구간에서 새 System UI ANR 창이
발견됐다(`window-boot2.txt`, `processes-boot2-anr.txt`). 당시 호스트 여유 메모리는 약
0.6~0.8GB로 낮아진 관측이 있으나 직접 원인으로 단정하지 않는다. 이 OS 구간의 클래스 실행은
환경 거부 진단으로만 기록하며, 다른 메서드가 통과하더라도 제품 성공 사례로 합산하지 않는다.
ANR 대화상자는 자동으로 닫지 않는다. 새 System UI ANR 위험이 해결됐다고 주장하지 않는다.

세 번째 OS 부팅에서도 새 System UI ANR 창이 관찰됐다(`window-boot3.txt`,
`processes-boot3-anr.txt`). 당시 호스트 여유 메모리는 약 3.7GB였으므로 메모리 부족만을
유일한 원인으로 확정할 수 없다. 이 준비 시도에서는 테스트를 시작하지 않았다.
추가 재부팅 반복 대신 부하 안정 뒤 자체 guest에서만 한 번 명시적으로 `Wait` 환경 복구를
수행했다(`recovery-action.txt`, `anr-dialog.xml`). 테스트 코드에 자동 닫기/재시도는 없다.
실제 focus가 런처로 돌아온 것을 확인하고 별도 정상 실행을 시작했다.

첫 OS 정상 단독·반복 6회와 세 번째 OS 복구 후 정상 클래스/실제 Activity 검사를 구분한다.
두 번째 OS의 환경 클래스 원시 결과는 4 통과·2 실패·오류/skip 0이며 시도 전체를 정상 통과 수에서
제외했다. 두 실패는 `ENVIRONMENT_SYSTEM_ANR`이고 해당 프로세스에 Back 전송 로그가 없다.
새로 관찰한 System UI 부팅 ANR은 **2회**다. 이력을 지우거나 정상 계측 통과로 덮어쓰지 않는다.

#### 전체 계측에서 새로 관찰한 공지 UI 실패

`WeeklyTimetableUiTest.recentNoticeAllLinkAndBottomTabReachS07AcrossSemesterChangeAndLogout`의
188행에서 `notice_list` 내부의 `합성 최근 공지`를 찾지 못했다. 컨테이너는 존재했지만
`performScrollToNode` 시점에 목표 항목이 없었고 scroll range는 0이었다. 같은 검사도 앞선
15건 연계 묶음에서는 통과했다. 전체 실행 중 포커스 표본은 테스트 앱이었으며 Back 환경 오류는 없었다.

해당 테스트는 컨테이너의 존재를 확인한 직후 항목으로 스크롤한다. `NoticeListViewModel`은
빈 초기 상태에서 `viewModelScope`로 Room 관찰을 시작하며, 컨테이너는 데이터 도착 전에도 생성된다.
따라서 항목 준비에 대한 대기 누락 가능성이 있으나 실패 순간의 Room 방출 순서를 추적하지 않았으므로
직접 원인 또는 이번 Back 변경과의 인과관계를 확정하지 않는다.

최소 수정 후보는 S07 진입 후 목표 데이터/필터 결과가 준비될 때까지 제한 시간으로 기다린 뒤
기존 스크롤 및 원문 출처 assertion을 그대로 수행하는 것이다. 이 파일과 공지 제품 코드는 이번
Back 안정화 범위에서 수정하지 않았다. 정해진 2회 단독 비교는 각각 1 통과·0 실패·0 skip이었다
(`notice-diagnostic-1/2.json`). 최종 `b84eaf4` 연계 15건과 전체 77건에서도 통과했다.
이 통과들로 최초 전체 계측의 실패를 지우거나 간헐성이 해결됐다고 판단하지 않는다.

### 남은 한계

최신 `b84eaf4` 수치와 초기 `16cce45` 수치를 합산하지 않는다. 새 guest 시작 전 호스트
여유 메모리 2.5GiB를 3회 연속 확인하는 자원 게이트를 사용했으며, 다른 작업자의
Java/ADB/guest를 종료해서 이 조건을 만들지 않았다.

System UI 부팅 ANR의 근본 원인을 해결한 변경이 아니다. native `dumpsys` 출력의 현재 포커스
형식을 읽지 못하는 기기는 환경 진단 불가로 실패한다. 실제 기기·API 24/25·모든 OEM에 대한
검증은 별도 필요하다. 합성 인증/학기 UI 검사를 실제 학교 계정 검증으로 확대하지 않는다.
제품 수정이 필요하다는 증거는 이번 정상 포커스 검증에서 나오지 않았다. 실제 MainActivity의
키/제스처 복귀와 원래 Navigation 경로 assertion이 모두 통과했고 `HEAD b84eaf4` 대비
제품 소스·Room 스키마·Gradle 파일의 작업 diff는 없다.
추가 수정 시에는 두 대상의 각 단독/반복, AppNavigationTest 6건, 실제 MainActivity 키/제스처,
계정·학기·상세 15건과 전체 계측, JVM Debug/Release 및 두 APK/Lint를 같은 순서로 재검증한다.
