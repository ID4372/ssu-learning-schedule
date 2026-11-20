# M2.3 마감 시각·KST·유형별 상태·정렬 검증

> 2026-11-21 · Refs #22 · 로컬 구현 및 합성 검증. 공식 LMS 과제 2건 대조 전이므로 수용 기준 전체 완료가 아니다.

## 작업 기준

- Worktree `m2-3-deadline-kst`, 브랜치 `ID4372/m2-3-deadline-kst`가 이미 준비된 깨끗한 상태에서 시작했다.
- `git fetch origin main` 후 `HEAD`와 최신 `origin/main`은 모두 `b84eaf4f807abb4520a23445196e5bc060483fac`. 요청한 M2.2 병합 커밋 포함을 확인했다.
- 기존 Worktree 및 미커밋 변경은 수정하지 않았다. 최초 작업은 로컬 구현·검증에 한정했고, 후속 사용자 지시에 따라 최종 자체 검토 후 Commit·Push·PR 생성까지 진행한다. 병합·Issue 종료는 수행하지 않는다.
- M2.1 공개 API와 M2.2 원문 Room 구조를 재사용한다. 확정된 7개 업무 모델, 식별자, Subject 관계, DB 스키마·버전, 인증 정책, Navigation, M4 위젯은 변경하지 않았다.

## 필드별 근거와 해석

일차 근거는 앱에 고정된 [LMS Android 1.6.13 sources JAR](https://repo.maven.apache.org/maven2/io/github/chlwhdtn03/lms-android/1.6.13/lms-android-1.6.13-sources.jar)이다. 이번 작업에서 다시 다운로드하여 SHA-256 `628088cc0906bb6d85199fba8a66c735a04d9987678904c09281d01ebe5e4670`을 확인했다. [M2.1 조사](13_M2_1_학습_API_사전_조사.md)의 해시와 같다. `TodoList.kt`, `AssignmentTodoPolicy.kt`, `TodoService.kt`의 실제 생성 코드를 확인했다. 아래 upstream 링크는 기존 조사에서 동일성을 확인했던 고정 커밋이다.

| 필드 | 확인된 의미·출처 | M2.3 처리 |
|---|---|---|
| `due_at` | [과제 정책](https://github.com/chlwhdtn03/LMS-API/blob/3e8b98685322ba03fc5c32693e8745cef8af6ff9/library/src/commonMain/kotlin/io/github/chlwhdtn03/internal/AssignmentTodoPolicy.kt): 상세 `due_at` 파싱 우선, 실패/없음이면 제출 `cached_due_date` 파싱값. 요청자 override를 반영하는 상세 경로라는 소스 주석 존재. [영상 변환](https://github.com/chlwhdtn03/LMS-API/blob/3e8b98685322ba03fc5c32693e8745cef8af6ff9/library/src/commonMain/kotlin/io/github/chlwhdtn03/internal/TodoService.kt): `content_data.due_at` 그대로 복사 | 일반 마감 후보. 명시적 offset을 파싱할 수 있을 때만 Domain `dueAt`으로 사용 |
| `due_date` | 두 유형 모두 위와 같은 일반 마감을 복사하는 호환 필드. 과제는 파싱된 Instant 문자열, 영상은 content 원문 | `due_at`이 비어 있을 때만 호환 후보로 사용. 둘 다 있으면 같은 Instant인지 검증. 충돌·비어 있지 않은 잘못된 값은 미확정 |
| `submission_deadline` | 두 유형에서 `late_at` 우선, 없으면 일반 due를 선택하는 라이브러리의 종료 기준. 독립적인 학교 원본 필드라고 볼 근거 없음 | 일반 마감 대체 금지, 원문 유지 |
| `late_at` | 과제 소스는 지각 제출 종료로 설명하며 TODO 반환 종료 조건에 사용. 영상도 종료 조건에 우선 사용 | 일반 마감 대체 금지. 영상의 학교 출석·지각 인정 정책과 정확한 UI 명칭은 미확정 |
| `lock_at` | 과제 상세에서 보존하는 접근 잠금 시각. 영상 TODO 생성에서는 미설정(기본 빈 값). TODO 종료 선택에는 사용하지 않음 | 일반 마감 대체 금지, 원문 유지 |

[Canvas 공식 Assignments API](https://developerdocs.instructure.com/services/canvas/resources/assignments)는 due와 lock을 별개 날짜로 정의하고 ISO 8601 시각 예시를 제공한다. 과제 상세 조회는 기본적으로 override를 적용한다고 명시한다. 이는 일반 마감과 접근 종료를 분리하는 근거이며, 숭실대 확장 필드 `late_at`, 영상 출석 정책, 실제 계정의 override 적용을 직접 검증한 것은 아니다. 학교 공식 문서에서 이 확장 필드 전체에 대한 시간대 계약을 확인하지 못했다.

과제 출력은 라이브러리가 선택한 상세/캐시 출처를 구별할 수 없으므로 캐시 마감의 최신성은 보장하지 않는다. 이 작업은 공개 TODO 출력의 일반 마감을 해석하며 원서버 원문 전체를 새로 수집하지 않는다.

## 시간·상태·정렬 정책

- `OffsetDateTime`과 `ISO_OFFSET_DATE_TIME`으로 명시된 Z/offset만 해석해 `Instant`로 변환한다. 날짜 단독, 시간대 없는 현지 문자열, 잘못된 날짜, 형식 오류는 null이다. 23:59:59나 KST/UTC offset을 추정하지 않는다.
- 두 일반 마감 후보가 충돌하거나 비어 있지 않은 후보가 잘못된 경우 null을 유지한다. late/lock/submission으로 보완하지 않는다. 원문 다섯 필드는 그대로 보존한다.
- `formatLearningDeadlineKst`는 기기 기본 시간대와 무관하게 `Asia/Seoul`로 표시하며 KST를 붙인다. M2.4에서 사용할 표시 함수만 제공하고 전체 S05는 구현하지 않는다.
- 모듈 09의 `learningDeadlineStatus`: null → UNKNOWN, due < now → EXPIRED, due >= now → UPCOMING. 정각의 예정 분류는 제출 가능 보장이 아니다.
- 앱 전체의 임박 기간은 미확정이므로 기본값을 고정하지 않았다. 승인된 양수 `Duration`을 전달할 때만 IMMINENT를 계산하며 예정 그룹 중 `due - now <= 기간`을 포함한다. 테스트의 24시간은 합성 입력일 뿐 제품 정책이 아니다.
- 설계 모듈 15의 168시간은 **위젯 전용 확정값**이다. 앱 목록 후보로는 24시간(당일 대응 강조), 168시간(주간 계획·위젯 일관성)이 있으나 앱 정책으로 채택하지 않는다. 위젯의 엄격한 미래 조건도 변경하지 않는다.
- `FilterAndSortLearningItemsUseCase`: Repository 범위 내에서 강좌 ID·유형 필터 교집합 → 현재/미래 마감 오름차순 → 지난 마감 내림차순 → 미상. 그룹 내 동률은 courseId, namespaced sourceKey, 유형, 제목 순이다. 식별자 없는 완전 동률은 안정 정렬로 입력 순서를 유지한다. 신규 ID는 만들지 않는다.
- 지난 그룹 내림차순 및 보조 키는 원 설계의 유보 사항을 보완하는 로컬 구현 결정이며 도메인 모델이나 마감 경계를 변경하지 않는다. 조회 상태·실패·캐시 성공 시각은 정렬 함수가 변경하지 않는다.
- Room에는 해석값을 별도 저장하지 않는다. 원문을 읽을 때 같은 resolver로 계산하여 원격 매핑/재조회 해석을 일치시킨다. migration·데이터 삭제 없음.

## 변경 파일

| 파일 (feature/learning 기준) | 변경 |
|---|---|
| `data/mapper/LearningDeadlineResolver.kt` | 출처 계약에 한정한 일반 마감 해석 |
| `data/mapper/LearningMapper.kt` | 원격 원문으로 검증된 Domain dueAt 생성 |
| `data/cache/RoomLearningCache.kt` | 동일 resolver로 재조회 시 복원 |
| `domain/usecase/FilterAndSortLearningItemsUseCase.kt` | 모듈 09 분류·필터·정렬 및 선택적 임박 기간 |
| `presentation/list/LearningDeadlineTime.kt` | Asia/Seoul 표시 함수 |
| JVM `LearningDeadlineTest.kt` | UTC/offset/KST, 미확정, 경계, 유형, 필터, 안정 정렬 |
| JVM `LearningIntegrationTest.kt` | 기존 null 기대값을 검증된 일반 마감으로 갱신 |
| Android `RoomLearningCacheTest.kt` | 원문·해석·관계·정렬 왕복 검증 추가 |
| 본 검증 보고서 | 근거·검증·한계·인계 기록 |

## 로컬 검증 결과

로그·배포물·격리 init script는 Git 제외 `.local/`에 둔다. 기존 환경의 JVM 17을 해당 프로세스에만 지정하며 전역 설정은 변경하지 않는다.

| 검증 | 결과 |
|---|---|
| 전체 JVM `:app:testDebugUnitTest` | **217개 통과**, 실패 0·오류 0·skip 0, 26 suites XML 합산. 신규 LearningDeadlineTest 12개 포함. 기존 캐시·동시성·로그아웃/학기 전환 회귀 포함 |
| 기존 PoC 합성 Python | **12개 통과**, 학교 서버 실행 검증이 아님 |
| Debug APK | `assembleDebug` 성공, 패키지 `kr.ac.ssu.learningschedule`을 aapt2로 확인. 일반 APK `.local/m23-standard-debug.apk` 보관 |
| Android 테스트 APK | `assembleDebugAndroidTest` 성공 |
| Lint | `lintDebug` 성공, **오류 0·경고 35**. 기존 M2.2와 동일한 수이며 feature/learning 위치 경고 0. baseline·억제·의존성 변경 없음 |
| 전체 품질 실행 | **BUILD SUCCESSFUL, 11분 23초**. `.local/quality.log` |
| 변경 검사 | `git diff --check` 통과 |

기존 Gradle deprecation, Kotlin 테스트 코드 경고, D8 Kotlin metadata 호환 경고와 native symbol strip 경고는 남아 있다. 경고를 해결했다고 주장하지 않는다. 초기 테스트 작성 스크립트가 기존 Android 파일을 Windows 기본 인코딩으로 읽다가 중단됐으며 UTF-8 명시 후 정상 작성했다. 제품 코드·빌드·테스트 실패가 아니며 테스트 통과로 집계하지 않는다.

```powershell
$env:JAVA_HOME = 'C:/Program Files/Unity/Hub/Editor/6000.3.21f1/Editor/Data/PlaybackEngines/AndroidPlayer/OpenJDK'
$env:ANDROID_HOME = 'C:/Users/SAMSUNG/AppData/Local/Android/Sdk'
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug --max-workers=1 --console=plain
python -B -m unittest discover -s poc/learning-api-research -v
git diff --check
```

다른 앱의 로그인·개인 캐시를 건드리지 않도록 Git 제외 init script에서 applicationId를 `.m23`, testApplicationId를 `.m23.test`로 지정했다. 제품 Gradle 파일은 변경하지 않았다. API 36 Pixel_8_Pro AVD를 `-read-only -no-window -no-audio -no-snapshot`으로 별도 포트 5586/5587에서 실행하고 전용 ADB 서버 5043을 사용했다. 기존 AVD 데이터·ADB 서버 5037을 초기화하거나 중지하지 않았다. 에뮬레이터가 5587 포트를 권장 범위 밖으로 경고했으나 부팅 후 연결·기동을 확인했다. 초기 부팅 중 connect 실패·offline 응답은 계측 결과로 세지 않는다.

계측 APK 격리 빌드는 **46초 성공**, 설치 두 건도 성공했다. 첫 계측은 **29개 중 1개 실패**했다. 신규 fixture의 `assignment:0`이 M2.2의 양수 ID 검증에서 거부된 것으로, 기존 28개 회귀는 통과했다. fixture만 양수 ID로 수정한 뒤 테스트 APK 재빌드 **11초 성공**, 재설치 후 동일한 3개 클래스를 전부 재실행했다. 최종 결과는 **29개 통과·실패 0·skip 0**, runner **OK (29 tests), 2.122초, INSTRUMENTATION_CODE=-1**이다. 최초 실패를 통과로 집계하지 않는다. 최종 로그는 `.local/room-instrumentation-final.log`, 최초 로그는 `.local/room-instrumentation.log`이다.

검증 범위: 신규 1개는 정상 UTC/offset·영상 시각·시간대 없는 값·날짜 단독·종료 시각만 있는 원문을 저장하고 재조회하여 모든 원문 필드, 해석된 dueAt, Subject 공유, 재정렬 결과가 일치함을 확인한다. 기존 28개는 학습·시간표·공지 Room 저장/삭제/실패 보존/범위 격리/원자적 롤백/마이그레이션/프로세스 DB 재오픈·Subject 참조 회귀다. API 24/25나 실제 기기에서의 실행 검증 및 전체 UI 계측을 수행한 것은 아니다. 사용한 전용 guest와 ADB 서버는 테스트 후 종료했다.

fixture 수정 및 계측 완료 후 일반 applicationId로 `:app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug`를 재실행하여 **BUILD SUCCESSFUL, 1분 40초**를 확인했다(`.local/final-quality.log`). 최종 Lint도 오류 0·경고 35, 학습 기능 위치 경고 0이다. 최종 `app/build/outputs/apk/debug/app-debug.apk`는 일반 패키지 `kr.ac.ssu.learningschedule`이며 `.local/m23-standard-debug.apk`와 같다. SHA-256은 `a1c3f524d925302c0a058472250e3240c7070145d80219deb91870f7ef9da421`이다. 최종 변경 파일은 보고서 포함 9개이며 UTF-8/LF와 `git diff --check`를 확인했다. 이 로컬 검증 당시에는 모든 변경이 미커밋 상태였다.

후속 최종 자체 검토에서 최신 `origin/main`이 여전히 `b84eaf4`임을 확인하고 신규 파일까지 포함한 전체 변경을 점검했다. 마감 필드 분리, offset/KST, 미확정 입력, 경계·정렬, 원문 복원 및 M2.2 관계·저장 장벽·마이그레이션 보존에 중대한 문제를 발견하지 않았다. 검증 XML과 원본 로그에서 JVM 217개, Android Room 29개, PoC 12개 및 APK·Lint 결과를 재확인했다. 마지막 수정은 깨진 문서 경로 주석과 본 보고서의 상태 설명뿐이며 실행 코드·테스트 동작은 변경하지 않아 로컬 테스트를 다시 실행하지 않았다. GitHub CI 결과는 PR checks와 최종 작업 보고에서 별도로 확인한다. 공식 LMS 대조와 영상 정책 검증은 계속 미완료다.

```text
gradlew.bat -I .local/isolation.gradle :app:assembleDebug :app:assembleDebugAndroidTest --max-workers=1 --console=plain
adb -P 5043 -s emulator-5586 install -r app/build/outputs/apk/debug/app-debug.apk
adb -P 5043 -s emulator-5586 install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -P 5043 -s emulator-5586 shell am instrument -w -r -e class kr.ac.ssu.learningschedule.feature.learning.RoomLearningCacheTest,kr.ac.ssu.learningschedule.core.database.RoomTimetableCacheTest,kr.ac.ssu.learningschedule.feature.notice.RoomNoticeCacheTest kr.ac.ssu.learningschedule.m23.test/androidx.test.runner.AndroidJUnitRunner
```

## 실제 LMS 수용 기준과 사용자 로컬 절차

**공식 LMS 과제 마감 2건 대조: 미완료.** 이 작업은 실계정 인증정보를 사용하거나 학교 서버에서 개인 과제를 조회하지 않았다. 합성 테스트 통과로 공식 UI 일치를 대체하지 않는다.

1. 사용자가 기존 정상 로그인 경로로 같은 계정·학기를 선택한다. 같은 시점의 공식 LMS 과제 상세 2건을 확인한다. 가능하면 일반 마감과 지각 허용 종료가 다른 과제를 포함한다.
2. 기존 PoC/공개 API 로컬 조회에서 같은 과제 ID를 메모리에서만 대응시키고 due_date/due_at/submission_deadline/late_at/lock_at의 필드별 존재·offset·값 차이를 확인한다. 원문·ID·제목·개인 URL·토큰·쿠키를 저장소나 공유 로그에 남기지 않는다.
3. 일반 마감의 명시된 offset을 Instant로 파싱한 뒤 Asia/Seoul로 표시하여 공식 과제 상세의 일반 마감과 비교한다. 지각 종료·잠금과 다른 값임을 별도로 확인한다. 사용자 override 또는 cached_due_date 대체 여부가 의심되면 확인 전 확정하지 않는다.
4. 마감 없는 과제, 날짜만/offset 없는 응답, 영상 일반 마감과 지각·출석 종료의 차이를 추가 확인한다. 공식 서버가 항목을 반환하지 않는 경우 앱이 유실시킨 것으로 단정하지 않는다.
5. 공유 보고에는 과제 A/B의 일치/불일치/판단 불가, 시간대 형식, 일반 마감과 종료 시각의 차이 유무만 남긴다. 두 건이 일치하기 전 Issue #22 수용 완료로 표시하지 않는다.

## 미검증 및 M2.4 인계

- 과제 2건 공식 UI 대조, 영상 출석 인정·지각 종료의 학교 의미, 시간대 없는 문자열 계약은 미확정이다.
- 공개 라이브러리는 이미 완료/지난/무마감 항목을 필터링할 수 있다. 이 작업은 반환된 과거·미상 항목과 기존 캐시의 분류를 지원하며 전체 수집 범위를 확장하지 않는다. videoCoverageVerified는 계속 false다.
- M2.4는 현재 Repository 상태를 유지하며 모듈 09 함수를 호출하고 유형·과목 필터, 예정/지난/정보 없음 표시를 연결한다. UNKNOWN은 원본 없음과 해석 미확정을 함께 뜻하므로 “정보 없음 또는 미확정”으로 안내한다.
- 임박 기간이 앱 정책으로 확정되기 전에는 임의 기본 배지를 붙이지 않는다. 표시 함수는 KST를 명시한다. 화면의 now 갱신 주기·수명주기 처리는 M2.4에서 결정한다.
- 전체 S05 UI·Navigation·홈/위젯 연결은 이번 작업 범위 밖이다. 기존 UI의 M2.3 후속 검증 안내는 M2.4 연결 시 실제 상태에 맞게 갱신한다.
