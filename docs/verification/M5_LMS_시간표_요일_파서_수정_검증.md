# M5 — LMS 시간표 요일 파서 결함 수정 및 검증 보고서

- **검증일:** 2026-11-24 (KST)
- **작업 브랜치 / Worktree:** `ID4372/m5-lms-timetable-parser` / `m5-lms-timetable-parser`
- **기준 브랜치 / 커밋:** `origin/ID4372/m5-ui-polish` (`beaf9cc`)
- **PR 대상:** `ID4372/m5-ui-polish`
- **선행 검증 근거:**
  - `docs/verification/M1_시간표_요일_파서_정합성_검증.md`
  - `docs/verification/M1_시간표_요일_파서_수정안_검증.md`
  - `docs/verification/M5_3_학교_원본_일치_및_보안_검증.md`
  - `docs/verification/patches/lms-api-1.6.13-timetable-day-parser.patch`

---

## 1. 원인 및 상위 버전 조사

### 1.1 공식 상위 버전 확인
- GitHub API(`chlwhdtn03/LMS-API`) 및 Maven Central(`io.github.chlwhdtn03:lms/maven-metadata.xml`) 확인 결과, 2026-11-24 기준 최신 릴리스는 여전히 **`1.6.13`** (2026-10-08, 커밋 `3e8b98685322ba03fc5c32693e8745cef8af6ff9`)이며 `1.6.14+` 공식 패치 버전은 존재하지 않는다.

### 1.2 수정 대상 결함 요약 (D1~D4, R3)
| ID | 결함 내용 | 영향 |
|---|---|---|
| **D1** | `TimetableService.parseTimetable`의 하드코딩 `defaults` 보정 및 `fromKoreanName(...) ?: DayOfWeek.MONDAY` 침묵 대체 | 헤더 누락·공백·범위 초과(`cc >= 8`)·영문/혼합/복수 요일 헤더가 오류 없이 `MONDAY`로 오배치됨 |
| **D2** | `DayOfWeek.fromKoreanName`의 `it.koreanName.startsWith(cleanName)` 및 `cleanName.startsWith(it.koreanName)` | `""`, `"   "` 입력이 `MONDAY` 반환, `"월요일/수요일"` 등 복수 요일 문자열이 `MONDAY`로 오인됨 |
| **D3** | `tableContent.indexOf(headerTag)` 및 `title="월요일"` 부재/0번 열 `role="columnheader"` 누락 처리 결함 | 동일 `<th role="columnheader">` 반복 시 전 요일 `MONDAY` 붕괴, 선행 테이블 `<th>` 혼입, +1 요일 밀림 발생 |
| **D4** | `TimetableCell`에서 요일 보정 여부/오류 전파가 사라져 정상 월요일과 기본값 월요일을 앱이 구별 불가 | 잘못 변환된 `MONDAY`가 `TimetableMapper` → Room 캐시 → S02/S03/S04/위젯으로 무차단 전파됨 |
| **R3** | `cc="0"` 교시 셀이 누락(`rowspan` 병합 등)되거나 공백인 행의 무조건 `continue` | 실제 수업 셀(`cc >= 1`)이 있는 원본 시간표 행이 예외 없이 침묵 탈락됨 |

---

## 2. 적용한 수정 방식 및 의존성 출처·라이선스

### 2.1 버전 추적 가능한 Apache-2.0 로컬 Gradle 모듈 (`:lms-api`)
Gradle 캐시 바이너리 변조, 출처 불명 JAR, 앱 계층 사후 요일 추정을 일체 사용하지 않고, 공식 Maven Central 소스 아카이브 기반의 버전 추적 가능한 로컬 Gradle Android Library(KMP Android target) 모듈 `:lms-api` (`third_party/lms-api/`)를 구성했다.

| 항목 | 내용 |
|---|---|
| 모듈 경로 | `third_party/lms-api/` (`settings.gradle.kts`에서 `:lms-api` 매핑) |
| 앱 의존성 교체 | `app/build.gradle.kts`: `implementation("io.github.chlwhdtn03:lms:1.6.13")` → `implementation(project(":lms-api"))` |
| 원본 저장소 / 버전 | `https://github.com/chlwhdtn03/LMS-API`, 태그 `1.6.13`, 커밋 `3e8b98685322ba03fc5c32693e8745cef8af6ff9` |
| 원본 소스 아카이브 | Maven Central `io.github.chlwhdtn03:lms-android:1.6.13-sources.jar` (SHA-256: `628088cc0906bb6d85199fba8a66c735a04d9987678904c09281d01ebe5e4670`) |
| 라이선스 및 고지 | Apache License 2.0 (`third_party/lms-api/LICENSE`), 수정 고지 (`third_party/lms-api/NOTICE`), 출처·업그레이드 절차 (`third_party/lms-api/UPSTREAM.md`) |
| 수정된 파일 | 전체 66개 Kotlin 파일 중 **2개 파일만 수정** (`Timetable.kt`, `TimetableService.kt`). 나머지 64개 파일(로그인·학기·학습·WebDynpro·AndroidManifest `LmsApiPlanContextProvider`)은 원본 `1.6.13` 그대로 유지 |

### 2.2 핵심 코드 변경
1. **`third_party/lms-api/src/commonMain/kotlin/io/github/chlwhdtn03/data/Lms/Timetable.kt`**
   - `DayOfWeek.fromKoreanName`: 공백/빈 문자열 즉시 `null` 반환, `entries.singleOrNull { it.koreanName == cleanName || it.koreanName.substring(0, 1) == cleanName }`로 정규화하여 월~일(전체명/1글자 약칭)만 허용하고 부분 문자열(`"월요"`), 영문/혼합(`"Friday"`, `"금(Fri)"`), 복수 요일(`"월/수"`, `"월화"`, `"월요일/수요일"`)을 모두 `null`로 거부(D2).
   - `TimetableDayParseFailureReason` (`MISSING_HEADER`, `UNSUPPORTED_HEADER`, `DUPLICATE_HEADER`, `HEADER_COLUMN_MISMATCH`) 및 `TimetableParseException` (`IllegalStateException` 하위 클래스) 추가(D4).
2. **`third_party/lms-api/src/commonMain/kotlin/io/github/chlwhdtn03/internal/TimetableService.kt`**
   - 하드코딩 `defaults` 테이블 및 `?: DayOfWeek.MONDAY` 폴백 완전 제거(D1).
   - `extractTimetableHtml`: `title="월요일"`/`title="월"` 부재 시 `<table ... ct="ST">` SmartTable 절단으로 선행 테이블 혼입 차단(D3).
   - `extractHeadersByColumn`: `<thead>` 또는 첫 `<th>` 포함 `<tr>` 범위에서 모든 `<th\b[^>]*>`를 수집하고, `cc` 속성 우선 매핑 및 `match.range.first` 기반 슬라이싱으로 `indexOf(headerTag)` 버그와 0번 열 `role` 누락 밀림 해소(D3).
   - `resolveDayOfWeek`: 열 밀림(`HEADER_COLUMN_MISMATCH`), 누락/공백/범위 초과(`MISSING_HEADER`), 미지원/복수 헤더(`UNSUPPORTED_HEADER`), 중복 요일 헤더(`DUPLICATE_HEADER`)를 `TimetableParseException`으로 명시적 실패 전파(D1, D3, D4).
   - `cc="0"` 교시 셀 누락/공백 행: 임의 교시 추정 없이 `period = ""`, `periodTime = ""`로 유지하고 실제 수업 셀(`cc >= 1`)을 침묵 탈락시키지 않음(R3).
3. **`app/src/main/java/kr/ac/ssu/learningschedule/core/integration/lms/LmsGateway.kt`**
   - `DefaultLmsGateway.timetable()` 콜백 복귀 시에도 `learning()`과 동일하게 `epoch == boundary.snapshot() && isAuthorized()` 재검증을 적용하여 로그아웃·계정/학기 전환 후 지연 응답 격리를 강화.
4. **동기화된 패치 기록 및 테스트**
   - `docs/verification/patches/lms-api-1.6.13-timetable-day-parser.patch`를 최종 적용 diff(복수 요일 차단 및 R3 포함)와 동기화.
   - `app/src/test/java/kr/ac/ssu/learningschedule/feature/timetable/LmsTimetableParserTest.kt` 신규 추가(8개 테스트 케이스).
   - `app/src/test/java/kr/ac/ssu/learningschedule/verification/M53SourceValidationAndSecurityTest.kt`의 D2 감지 테스트를 패치 반영 검증(`patchedLmsApiFixesEmptyDayNameFallbackDefectD2`)으로 갱신.

---

## 3. 수정 전 재현 vs 수정 후 검증 결과

동일한 신규 회귀 테스트 스위트(`LmsTimetableParserTest`, 8건)를 **수정 전 패키징된 `io.github.chlwhdtn03:lms:1.6.13`**과 **수정 후 `:lms-api` 모듈**에 각각 실행했다.

| 테스트 케이스 | 검증 항목 | 수정 전 (`lms:1.6.13`) | 수정 후 (`:lms-api`) |
|---|---|---|---|
| `d2_fromKoreanNameSupportsAllSevenDaysAndRejectsBlankInvalidOrMultiDay` | 월~일(전체/약칭), 공백, 부분/영문/혼합/복수 요일 | **FAIL** (`""` → `MONDAY`) | **PASS** |
| `parsesAllSevenDaysRepeatedClassesAndOverlapsAccurately` | 월~일 7일 정상, 동일 과목 반복(월/수), 동시간대 겹침, `TimetableMapper` 매핑 | PASS | **PASS** |
| `d1_missingHeaderBlankHeaderAndOutOfRangeColumnNeverFallbackToMonday` | `<thead>` 누락, 공백 헤더, `cc="8"` 범위 초과 | **FAIL** (예외 없이 `MONDAY` 보정) | **PASS** (`MISSING_HEADER`) |
| `d1_unsupportedEnglishMixedAndMultiDayHeadersFailExplicitly` | `Friday`, `금(Fri)`, `월/수`, `월요일/수요일` | **FAIL** (예외 없이 `MONDAY` 보정) | **PASS** (`UNSUPPORTED_HEADER`) |
| `d3_identicalHeaderTagsWithoutTitleAndMissingRoleOnTimeColumnAndPrecedingTable` | 동일 `<th role="columnheader">` `indexOf` 버그, 0번 열 `role` 누락, 선행 테이블 혼입 | **FAIL** (전 요일 `MONDAY` 붕괴) | **PASS** (월/수/금 정확 복원) |
| `d3_leadingSelectionColumnShiftAndDuplicateDayHeadersFailExplicitly` | 선행 선택 열 밀림, 중복 요일 헤더 | **FAIL** (밀림/중복 미검출) | **PASS** (`HEADER_COLUMN_MISMATCH`, `DUPLICATE_HEADER`) |
| `r3_rowsWithoutPeriodCellOrWithIncompleteFieldsAreNotSilentlyDropped` | `cc="0"` 누락/공백 행 보존 및 불완전 시각(`미정`) `session=null` 격리 | **FAIL** (`cc="0"` 누락/공백 행 침묵 탈락) | **PASS** (3건 모두 보존, 불완전 셀 `session=null`) |
| `d4_parseFailurePreservesExistingCacheAndNeverPersistsFallbackMonday` | 파싱 실패 시 `TimetableFailure.SERVICE` 전파, 기존 정상 캐시 보존, `MONDAY` 오염 차단 | **FAIL** (`Friday`가 `MONDAY`로 캐시 덮어씀) | **PASS** (기존 금요일 캐시 보존) |

---

## 4. 자동 검증 실행 수치

| 항목 | 명령 / 대상 | 결과 |
|---|---|---|
| 수정 전 재현 (`lms:1.6.13`) | `./gradlew :app:testDebugUnitTest --tests "*.LmsTimetableParserTest"` | 8건 중 **7건 FAIL / 1건 PASS** (D1~D4, R3 재현 확인) |
| 전체 JVM 단위 테스트 (수정 후) | `./gradlew :app:testDebugUnitTest --rerun-tasks` | **339/339 PASS** (41개 스위트, 실패 0, 스킵 0) |
| Debug APK 빌드 | `./gradlew :app:assembleDebug` | **PASS** (`app-debug.apk`, 20,916,739 bytes) |
| AndroidTest APK 빌드 | `./gradlew :app:assembleDebugAndroidTest` | **PASS** (`app-debug-androidTest.apk`, 1,467,676 bytes) |
| Android Lint | `./gradlew :app:lintDebug` | **PASS** (오류 **0** / 경고 41) |
| 공백/포맷 검사 | `git diff --check` | **PASS** (오류 0) |

### 파일 소유 범위 준수 확인
- 수정 금지 경로(`feature/timetable/presentation/`, `app/home/`, `app/settings/`, `app/theme/`, `feature/learning/`, `feature/notice/`, `feature/widget/`) 변경 **0건**.

---

## 5. 미검증 항목 (`UNVERIFIED`) 및 운영 한계

1. **실제 학교 u-SAINT (`ZCMW2102`) 운영 원본 1:1 대조 — `UNVERIFIED`**
   - 본 검증은 비인증 합성 HTML 및 단위/저장소 회귀 테스트 기준이며, 실계정 로그인을 통한 현재 학기 u-SAINT 원본 HTML 및 전체 세션 1:1 대조는 수행하지 않았다.
2. **비공식 LMS API 운영 접근 허용 여부 — `UNVERIFIED`**
   - `chlwhdtn03/LMS-API`는 숭실대학교 공식 SDK가 아닌 비공식 Apache-2.0 라이브러리이며, 본 요일 파서 패치 성공이 학교 운영 서버의 제3자 앱 접근 허용이나 향후 HTML/인증 구조 변경 내성을 보장하지 않는다.
3. **실기기 Android 계측(`connectedDebugAndroidTest`) 및 logcat 런타임 점검 — `UNVERIFIED`**
   - Debug APK 및 AndroidTest APK 빌드만 검증했으며, 실기기/에뮬레이터 런타임 실행 및 외부 라이브러리 logcat 점검은 별도 수동/계측 단계에서 확인해야 한다.
