# M4.1 — Jetpack Glance 기본 위젯 및 런처 설치 검증

작성일: 2026-11-21 (KST). 대상: [Issue #31](https://github.com/ID4372/ssu-learning-schedule/issues/31).

## 1. 구현 범위와 아키텍처 선택

Worktree `m4-1-glance-foundation`, 브랜치 `ID4372/m4-1-glance-foundation`에서 최신 `origin/main`(`c4670631f37027a893df0ab0b522daa26c725220`) 기준으로 구현했다. 기존 로컬 변경은 없었으며 Commit·Push·PR 생성은 수행하지 않았다.

### 구현 범위
- **Jetpack Glance 기반 위젯 등록**: `androidx.glance:glance-appwidget:1.1.1`, `androidx.glance:glance-material3:1.1.1`을 추가하고 `feature/widget/` 하위에 `SsuScheduleWidget`, `SsuScheduleWidgetReceiver`를 구현했다. `AndroidManifest.xml`과 `res/xml/ssu_schedule_widget_info.xml`에 홈 화면 전용(`home_screen`) 위젯 프로바이더를 등록했다.
- **Room 캐시 읽기 전용 경계**: 기존 단일 `AppDatabase`(`school-cache.db`)와 `RoomTimetableCache`, `RoomLearningCache`의 읽기 경로만 좁은 어댑터(`ReadOnlyTimetableCacheSource`, `ReadOnlyLearningCacheSource`)로 감싸 `RoomWidgetCacheReader`가 조회하도록 구성했다.
- **안전한 기본 상태 화면(S09 기초)**: M4.1에서는 실제 개인 수업명·강의실·과제 제목을 화면에 노출하지 않고, 다음 5가지 기본 상태를 구분해 표시한다.
  1. 로그인 필요 (`WidgetUiState.LoginRequired`)
  2. 학기 선택 필요 (`WidgetUiState.SemesterRequired`)
  3. 데이터 없음 (`WidgetUiState.NoData`: 조회 전 vs 정상 0건 구분)
  4. 데이터 읽기 실패 (`WidgetUiState.ReadFailed`: 저장소/무결성 오류, 범위 불일치, 캐시 없는 동기화 실패 구분)
  5. 유효한 캐시 접근 가능 (`WidgetUiState.CacheAvailable`: 개인 내용 없이 건수·동기화 경고·KST 원본 마지막 성공 시각만 표시)

### 아키텍처 선택 및 경계 준수
- 기존 5개 서브시스템·17개 기능 모듈·7개 도메인 모델(`core/domain/model/`), Room DB 스키마(v3)·Migration, 기존 Repository 계약 및 세션 정리 계약을 변경하지 않았다.
- `feature/widget/`가 `app/SsuScheduleApplication`을 역참조하지 않도록 `WidgetDependencyProvider` 경계 인터페이스를 `feature/widget/presentation/`에 두고 `SsuScheduleApplication`이 이를 구현하도록 했다.
- 위젯의 Domain 계층(`feature/widget/domain/`)은 Android `Context`, Room, Glance, `app/`에 의존하지 않는다.
- 기존 `GetCurrentClassesUseCase`, `GetNextClassesUseCase`, `FilterAndSortLearningItemsUseCase` 로직을 복제하지 않았다(전체 수업·학습 요약 조합은 M4.3 책임).
- M4.2(DataStore 표시 설정), M4.3(현재·다음 수업 및 7일 마감 1/2/4개·'그 외 N개'), M4.4(WorkManager 15분 주기·동기화/로그아웃 즉시 갱신), M4.5(S04/S05/S06 딥링크 및 콜드 스타트 복원) 기능은 미리 구현하지 않았다.

## 2. 변경된 파일 목록

Kotlin 공통 접두사: `app/src/main/java/kr/ac/ssu/learningschedule/`.

| 파일 | 구분 | 설명 |
|---|---|---|
| `gradle/libs.versions.toml` | 수정 | `glance = "1.1.1"`, `androidx-glance-appwidget`, `androidx-glance-material3` 추가 |
| `app/build.gradle.kts` | 수정 | Glance appwidget·material3 의존성 연결 |
| `app/src/main/AndroidManifest.xml` | 수정 | `SsuScheduleWidgetReceiver` 및 `APPWIDGET_UPDATE`·provider 메타데이터 등록 |
| `app/src/main/res/xml/ssu_schedule_widget_info.xml` | 신규 | 홈 화면 전용(`home_screen`), `updatePeriodMillis="0"`, `glance_default_loading_layout` 지정 |
| `app/src/main/res/values/strings.xml` | 수정 | `widget_name`, `widget_description` 리소스 추가 |
| `app/SsuScheduleApplication.kt` | 수정 | `WidgetDependencyProvider` 구현, 기존 `RoomTimetableCache`/`RoomLearningCache` 인스턴스 공유 및 `RoomWidgetCacheReader` 연결 |
| `feature/widget/domain/model/WidgetCacheModels.kt` | 신규 | `WidgetVerifiedScope`, `WidgetCacheSnapshot`, `WidgetCacheReadResult` 등 읽기 전용 도메인 결과 모델(`toString()` 개인정보 마스킹) |
| `feature/widget/domain/repository/WidgetCacheReader.kt` | 신규 | 위젯 읽기 전용 캐시 조회 계약 |
| `feature/widget/data/ReadOnlyWidgetCacheSources.kt` | 신규 | 시간표·학습 캐시의 `read(scope)`만 노출하는 읽기 전용 어댑터 |
| `feature/widget/data/RoomWidgetCacheReader.kt` | 신규 | 인증·학기·범위 전후 검증, `Dispatchers.IO` 비동기 읽기, 실패·빈 상태·범위 불일치 분류 |
| `feature/widget/presentation/WidgetDependencyProvider.kt` | 신규 | `feature/widget` → `app/` 역참조 차단 경계 |
| `feature/widget/presentation/WidgetUiState.kt` | 신규 | M4.1 5종 기본 위젯 상태 모델(개인 수업·학습 원문 비노출) |
| `feature/widget/presentation/WidgetUiStateMapper.kt` | 신규 | `WidgetCacheReadResult` → `WidgetUiState` 변환 및 KST(`Asia/Seoul`) 시각 포맷 |
| `feature/widget/presentation/SsuScheduleWidget.kt` | 신규 | `GlanceAppWidget` 구현, 비동기 상태 로드, M3 Glance 기본 레이아웃 |
| `feature/widget/presentation/SsuScheduleWidgetReceiver.kt` | 신규 | `GlanceAppWidgetReceiver` 구현 |
| `app/src/test/java/kr/ac/ssu/learningschedule/feature/widget/RoomWidgetCacheReaderTest.kt` | 신규 | JVM 단위 테스트 11건(인증 부재, 정리 중, 학기 미선택, 범위 불일치, 읽기/무결성 오류, 동시 로그아웃/학기 전환 등) |
| `app/src/test/java/kr/ac/ssu/learningschedule/feature/widget/WidgetUiStateMapperTest.kt` | 신규 | JVM 단위 테스트 2건(5종 상태 매핑·KST 시각·개인정보 비노출, 계층 의존성 경계 검증) |
| `app/src/androidTest/java/kr/ac/ssu/learningschedule/feature/widget/SsuScheduleWidgetIntegrationTest.kt` | 신규 | Android 계측 테스트 4건(AppWidgetProvider 등록, Activity 미실행 콜드 미인증 상태, 빈 브로드캐스트 처리, 실 Room 인증·범위 격리) |
| `docs/verification/24_M4_1_Glance_기본_위젯_검증.md` | 신규 | 본 검증 보고서 |

## 3. Room 읽기 전용 경계

- **단일 DB 재사용**: 새 Room DB나 테이블을 생성하지 않고 `SsuScheduleApplication`의 단일 `AppDatabase`(`school-cache.db`)를 공유한다.
- **컴파일 수준 쓰기·네트워크 차단**: `RoomWidgetCacheReader`는 `ReadOnlyTimetableCacheSource.read(scope)`와 `ReadOnlyLearningCacheSource.read(scope)`에만 의존한다. `replace()`, `save()`, `failure()`, `clearPersonalData()`, `refresh()`, `LmsGateway`를 참조할 수 없어 위젯이 LMS/u-SAINT 서버에 접근하거나 캐시를 변경할 수 없다.
- **비동기 IO 실행**: `RoomWidgetCacheReader.readCurrentScope()`는 `withContext(ioDispatcher)`(기본 `Dispatchers.IO`)에서 Room 조회를 수행해 UI 메인 스레드를 차단하지 않는다.
- **시간표·학습 범위 차이 반영**:
  - 학습 캐시는 `LearningIdentity.scope(ownerKey, lmsTermId, LearningQuery.TODO)`를 사용해 LMS 학기 ID만으로 조회한다.
  - 시간표 캐시는 `selected.semester`가 바인딩된 경우에만 `CacheScope(ownerKey, lmsTermId, academicYear, term, "timetable")`로 조회하며, 미바인딩 시 `SCOPE_UNBOUND`로 구분한다.

## 4. 인증·학기·캐시 검사 방법

현재 `AuthRepositoryImpl`은 프로세스 메모리에서 인증 세션을 관리한다. M4.1에서는 인증정보 영구 저장, 자동 로그인, 세션 복원 기능을 도입하지 않는다.

1. **사전 검증(Pre-check)** — Room 접근 전에 수행:
   - `authState.status == AuthStatus.AUTHENTICATED && !authState.isCleaningUp && authState.session != null && session.studentNumber.isNotBlank()`를 모두 만족하지 않으면 즉시 `Unauthenticated`를 반환하며 Room을 전혀 읽지 않는다.
   - **앱 프로세스 종료 후 재시작**(초기 `SIGNED_OUT`, Room 캐시 잔존 가능)과 **명시적 로그아웃**(`isCleaningUp = true` 또는 `SIGNED_OUT`)을 모두 비인증으로 처리한다. **Room 캐시 존재 여부, 저장된 학번 해시, 마지막 선택 학기를 로그인 증거로 사용하지 않는다.**
   - `semesterState.failure == SemesterFailure.READ`이면 `ReadFailure(SEMESTER_READ_FAILED)`를 반환한다.
   - `semesterState.isRestoring || semesterState.isSaving || semesterState.session != authSession`이면 `ScopeMismatch`를 반환하고 Room을 읽지 않는다.
   - `selected == null || !selected.isSelectable`이면 `SemesterRequired`를 반환한다.
2. **사후 재검증(Post-check)** — Room IO 읽기 직후 수행:
   - 읽기 도중 로그아웃·세션 만료·계정 전환이 발생하면 읽은 스냅샷을 즉시 폐기하고 `Unauthenticated`를 반환한다.
   - 읽기 도중 `selectionGeneration` 또는 `selected` 학기가 변경되면 읽은 스냅샷을 폐기하고 `ScopeMismatch`를 반환한다.
3. **오류·빈 상태·정상 캐시 구분**:
   - Room 무결성 위반(`IllegalArgumentException`/`IllegalStateException`)은 `DATA_INTEGRITY_FAILED`, 일반 예외는 `STORAGE_READ_FAILED`로 분류한다.
   - 양쪽 캐시 모두 `null`이면 `Empty(isSyncedEmpty = false)`, 정상 0건 응답이 저장돼 있으면 `Empty(isSyncedEmpty = true)`로 구분한다.
   - 저장된 캐시 없이 동기화 실패 메타데이터만 존재하면 `ReadFailure(SYNC_FAILED_NO_CACHE)`로 분류해 정상 빈 상태로 오인시키지 않는다.
4. **개인정보 보호**:
   - `WidgetVerifiedScope`는 학번 원문 대신 `CacheScope.ownerKey(studentNumber)`(SHA-256)만 보관하며, 위젯 모델 전반의 `toString()`을 마스킹한다.
   - `WidgetUiState.CacheAvailable`도 M4.1에서는 개인 과목명·강의실·과제 제목을 표시하지 않는다.

## 5. 테스트·빌드·Lint 결과

실행 환경(현재 PowerShell 프로세스 한정):
- `JAVA_HOME`: `C:/Program Files/Unity/Hub/Editor/6000.3.21f1/Editor/Data/PlaybackEngines/AndroidPlayer/OpenJDK` (JDK 17)
- `ANDROID_HOME`: `C:/Users/SAMSUNG/AppData/Local/Android/Sdk`
- Gradle 명령: `.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug --max-workers=1 --console=plain`

| 항목 | 실행 위치 | 결과 | 비고 |
|---|---|---|---|
| JVM 전체 단위 테스트 | 로컬 | **248개 통과** (30 suites, 실패·오류·skip 0) | 기존 235개 + M4.1 신규 13개(`RoomWidgetCacheReaderTest` 11, `WidgetUiStateMapperTest` 2) |
| Debug APK 빌드 | 로컬 | **성공** (`assembleDebug`) | 설치 가능한 APK 생성 확인 |
| Android 테스트 APK 빌드 | 로컬 | **성공** (`assembleDebugAndroidTest`) | 테스트 APK 컴파일 확인 |
| Android Lint | 로컬 | **성공** (오류/Fatal 0, 경고 37) | 위젯 신규/수정 Kotlin·XML·Manifest 파일 경고 **0건**. 기존 35건 대비 +2건은 `libs.versions.toml`의 `androidx.glance:glance-appwidget`·`glance-material3` (`1.1.1` → `1.2.0` 가능)에 대한 `GradleDependency` 경고 |
| `git diff --check` | 로컬 | **통과** | 공백·개행 오류 없음 |
| M4.1 Android 계측 (`SsuScheduleWidgetIntegrationTest`) | 로컬 에뮬레이터 (`Pixel_8_Pro` API 36, 포트 `5598`, 전용 ADB `5049`) | **4개 통과** (`OK (4 tests)`, 4.549s) | AppWidgetProvider 등록, Activity 미실행 콜드 미인증 상태, 빈 브로드캐스트, 실 Room 인증·범위 격리 |
| 핵심 Android 회귀 계측 | 로컬 에뮬레이터 (`5598`/ADB `5049`) | **31개 통과** (`OK (31 tests)`, 158.431s) | `RoomTimetableCacheTest`, `RoomLearningCacheTest`, `AuthenticationUiTest`, `AppNavigationTest` |
| Android CI 계측 | GitHub Actions CI | **미실행 (CI 범위 밖)** | Android CI는 실제 계측을 실행하지 않으므로 위 로컬 계측 결과와 구분한다 |

> 참고(초기 빌드 및 에뮬레이터 진단 이력):
> 1. 최초 `:app:compileDebugUnitTestKotlin`에서 신규 테스트 픽스처의 `LearningItem.dueAt` 타입을 `String`으로 잘못 지정해 컴파일 실패 1회가 있었고, `Instant.parse(...)`로 수정한 뒤 전체 빌드·테스트·Lint가 `BUILD SUCCESSFUL (7m 49s)`로 통과했다.
> 2. 최초 에뮬레이터 실행 시 PowerShell 세션에 `ANDROID_HOME`/`ANDROID_SDK_ROOT`가 지정되지 않아 `emulator.exe`가 조기 종료됐고 후속 `adb wait-for-device`가 무한 대기하는 문제가 발생했다. 작업을 중단·진단한 뒤 `ANDROID_HOME`/`ANDROID_SDK_ROOT` 지정 및 프로세스 조기 종료 감지·90초 타임아웃을 적용한 1회 재시도에서 정상 부팅(56초/72초) 및 계측 실행·안전 종료(`emu kill` + `adb -P 5049 kill-server`)를 완료했다.

## 6. 실제 위젯 렌더링 검증 결과

설치 가능한 APK 빌드와 실제 Android OS 위젯 등록·런처 배치 검증을 구분해 기록한다.

- **검증 완료 (로컬 API 36 에뮬레이터)**:
  - `app-debug.apk` 설치 후 `adb -P 5049 -s emulator-5598 shell dumpsys appwidget`에서 `ProviderId{user:0, app:10217, cmp:ComponentInfo{kr.ac.ssu.learningschedule/kr.ac.ssu.learningschedule.feature.widget.presentation.SsuScheduleWidgetReceiver}}` (`zombie=false`) 등록을 확인했다.
  - `AppWidgetManager.getInstalledProvidersForPackage(...)` 계측에서 `WIDGET_CATEGORY_HOME_SCREEN` 설정, 잠금화면(`WIDGET_CATEGORY_KEYGUARD`) 미포함, `updatePeriodMillis == 0`, 최소 크기(`minWidth`, `minHeight`)가 정상 등록됨을 확인했다.
  - 앱 Activity(`MainActivity`)를 실행하지 않은 콜드 상태에서 `SsuScheduleWidget.loadWidgetUiState(context)`가 안전하게 `WidgetUiState.LoginRequired("로그인 필요")`를 반환하고 `GlanceAppWidgetManager.getGlanceIds(...)` 및 `SsuScheduleWidgetReceiver.onReceive(...)`가 예외 없이 동작함을 확인했다.
- **미검증 (수동 런처·실기기 영역)**:
  - 에뮬레이터가 헤드리스(`-no-window`) 모드로 실행되어 Android 홈 런처 UI에서 사용자가 직접 위젯 피커로 드래그해 추가·크기 조절·제거·재표시하는 시각적 렌더링은 확인하지 못했다.
  - 실제 물리 기기 및 `minSdk 24`/`25` 구버전 런처에서의 Glance RemoteViews 렌더링·글꼴 크기별 레이아웃은 미검증이다.

## 7. 남은 위험 및 미검증 범위

1. **M4.4 설계 위험 — 프로세스 재시작 시 인증 세션 부재**:
   - 현재 `AuthRepositoryImpl`은 프로세스 메모리 내에서만 세션을 유지한다. 앱 프로세스가 OS에 의해 종료·재시작되면 Room 캐시가 남아 있더라도 `RoomWidgetCacheReader`는 안전하게 `Unauthenticated`(`로그인 필요`)를 반환하므로, 사용자가 앱을 다시 열어 로그인하기 전까지 위젯에 일정이 표시되지 않는다.
   - 이는 M4.1에서 의도한 보안 불변 조건이며, 백그라운드/프로세스 재시작 환경에서의 위젯 갱신 정책 및 세션 전략은 M4.4 설계 검토 대상이다.
2. **M4.4 필수 수용 검증 — 이전 렌더링 개인정보 잔존 및 로그아웃 즉시 갱신**:
   - M4.1에서는 `SsuScheduleWidget`이 개인 수업·학습 내용을 표시하지 않으며, 로그아웃 이벤트에서 위젯을 즉시 재렌더링하는 연결도 포함하지 않는다.
   - M4.3에서 개인 일정 요약이 표시되기 시작하면, 이미 런처에 그려진 RemoteViews에 이전 계정의 개인정보가 남지 않도록 **로그아웃 시 즉시 비인증 상태로 위젯 갱신을 요청·반영하는 동작**을 M4.4에서 반드시 검증해야 한다.
3. **미검증 범위**:
   - 홈 런처 UI 상의 실제 위젯 추가·크기 조절·제거·재표시 시각 검증
   - 실제 물리 Android 기기 및 `minSdk 24`/`25` 환경 런타임 검증
   - 이번 로컬 회귀(31개) 외 나머지 Android 계측 테스트 스위트 전체 재실행
   - 기존 Gradle 8.13 deprecated 경고 및 D8 Kotlin metadata 파싱 경고(기존 빌드 환경 유래, M4.1에서 빌드 도구 버전 미변경)

## 8. M4.2~M4.5에서 재사용할 인터페이스

| 인터페이스 / 컴포넌트 | 위치 | 후속 단계 재사용 방식 |
|---|---|---|
| `WidgetCacheReader` | `feature/widget/domain/repository/` | M4.3 `BuildWidgetSummaryUseCase`와 M4.4 `WidgetRefreshWorker`가 현재 검증된 범위의 시간표·학습 스냅샷을 읽기 전용으로 조회 |
| `WidgetCacheReadResult` / `WidgetCacheSnapshot` | `feature/widget/domain/model/` | M4.3에서 `snapshot.timetable.snapshot`, `snapshot.learning.state`, `latestSucceededAt`, `hasSyncWarning`을 기존 06/09 UseCase에 전달 |
| `WidgetDependencyProvider` | `feature/widget/presentation/` | M4.2 `WidgetSettingsRepository`, M4.4 `WidgetRefreshCoordinator` 등을 `SsuScheduleApplication`과 역참조 없이 연결하는 진입점 |
| `SsuScheduleWidget` | `feature/widget/presentation/` | M4.3에서 `SizeMode.Responsive` 및 수업·학습 요약 UI로 확장, M4.4에서 `updateAll(context)` 호출 대상, M4.5에서 항목별 클릭 액션(`S04`/`S05`/`S06`) 연결 |
| `SsuScheduleWidgetReceiver` | `feature/widget/presentation/` | M4.4에서 위젯 최초 추가/전체 제거 시 WorkManager 15분 주기 작업 등록·해제 생명주기 훅 연결 |
| `WidgetUiStateMapper` | `feature/widget/presentation/` | M4.3에서 `BuildWidgetSummaryUseCase` 결과를 상태별 Glance UI 모델로 매핑할 때 KST 포맷·오류 분류 규칙 재사용 |
