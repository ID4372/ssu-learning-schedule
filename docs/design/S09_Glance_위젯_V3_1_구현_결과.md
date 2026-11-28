# S09 Glance 위젯 V3 · V3.1 구현 결과

> **2026-11-28 문서 안내:** 이 문서는 초기 위젯 구현 기록이다. 이후 09~24시 범위·21개 렌더링 상태·한 화면 강의실 표시를 보완했다. [현재 현황](../PROJECT_STATUS.md), [강의실 보완](../verification/Classroom_LMS_2026-11-28.md)을 참고한다.

## 1. Worktree 및 브랜치

- **Repository:** `ID4372/ssu-learning-schedule`
- **기준 브랜치 / 커밋:** `origin/main` (`57735d1b87d42aebe18e46e87e11579d67b5137e`)
- **작업 브랜치:** `ID4372/m5-ui-s09-widgets`
- **Worktree:** `C:/Users/SAMSUNG/orca/workspaces/ssu-learning-schedule/m5-ui-s09-widgets`
- **PR 대상:** `main`

## 2. 기존 요약 위젯 V3 변경 내용

기존 `SsuScheduleWidget` 및 `SsuScheduleWidgetReceiver` 인스턴스를 보존하면서 Figma V3 디자인과 S08 공통 설정을 반영했다.

- **공통 위젯 테마 및 토큰 (`WidgetTheme.kt`):**
  - `WidgetDependencyProvider.appPreferencesRepository`에서 S08 `AppThemePreference` (`LIGHT` / `DARK` / `SYSTEM`)를 읽어 수동 라이트·다크 고정 또는 시스템 주간/야간 자동 전환(`androidx.glance.color.ColorProvider(day, night)`)을 적용한다.
  - 설정 저장소 읽기 실패 시 `AppUserPreferences.DEFAULT`로 안전하게 폴백한다.
- **Glance 전용 마감 체력바 (`WidgetDeadlineHealthBar`):**
  - 일반 Compose `DeadlineHealthProgressBar` 대신 Glance 네이티브 `LinearProgressIndicator`로 구현했다.
  - S08의 `DeadlineHealthBarCalculator`와 `DeadlineHealthBarPolicy`를 그대로 재사용해 임박(빨강)·주의(노랑)·여유(초록) 색상과 남은 시간 비율을 계산한다.
  - 마감 없음(`NO_DEADLINE`) 및 지난 마감(`PAST_DUE`)은 예정 마감 막대나 남은 시간 문구로 표시하지 않는다.
  - 위젯 학습 목록 조회 범위(168시간)와 체력바 최대 표시 기간(`maxDurationHours`)을 분리 유지했다.
- **크기별 V3 레이아웃 (`WidgetSizeBuckets` 기준):**
  - **소형 (`110×110dp`):** `"SSU 일정"` 헤더, 지금/다음 수업 중심 요약, 수업 표시 비활성화 또는 수업 없음 시 학습 전용 대체 표시 + 체력바.
  - **중형 (`220×170dp`):** `"숭실 학습 일정"` + `MM/dd 요일` 헤더, 청록 톤 현재·다음 수업 카드, 가까운 학습 마감 + 컴팩트 남은 시간(`D-N` / `N시간`) + 체력바, 원본 갱신 시각.
  - **대형 (`280×260dp`):** `"숭실 학습 일정"` + `M월 d일` 헤더, `"오늘의 수업"` 카드(현재·다음 구분선), `"다가오는 마감"`(7일 이내) 다건 + 남은 시간 + 체력바, 하단 `"그 외 N개 ›"` / `"전체 학습 일정 ›"`(S05 이동) + 갱신 시각.
- **상태 보존:** 로그인 필요, 학기 선택 필요, 정상 0건/미조회, 읽기 실패, 오래된 캐시 경고, 수업/학습 표시 설정(최소 1개 유지) 계약을 그대로 유지했다.

## 3. 신규 주간 시간표 위젯 V3.1 구현 내용

기존 요약 위젯을 대체하지 않고 별도의 독립 AppWidget으로 등록했다.

- **Android 독립 등록:**
  - `SsuWeeklyTimetableWidget` (`GlanceAppWidget`)
  - `SsuWeeklyTimetableWidgetReceiver` (`GlanceAppWidgetReceiver`)
  - `app/src/main/res/xml/ssu_weekly_timetable_widget_info.xml` (`minWidth="250dp"`, `minHeight="250dp"`, `targetCellWidth="5"`, `targetCellHeight="5"`, `home_screen` 전용)
  - `AndroidManifest.xml`에 두 번째 `<receiver>` 등록 및 `strings.xml`에서 `"숭실 학습 일정 요약"` / `"숭실 주간 시간표"`로 구분.
- **주간 시간표 UI 및 매퍼 (`WeeklyTimetableWidgetState.kt`, `WeeklyTimetableWidgetMapper.kt`):**
  - 월~금 5열 · 09~19시 세로 시간축 · 오늘 요일 열 강조 · 실제 시작·종료 시각에 비례하는 수업 블록 배치.
  - S03 `WeeklyTimetablePresentation`과 동일한 `colorGroupKey` 및 6색 모듈러 팔레트(Light/Dark)로 과목색 일관성 유지.
  - 동시간대 겹침 수업은 요일 내 레인(lane)을 분리해 터치 대상이 가려지지 않도록 처리.
  - 실제 토·일 수업, 09~19시 외 수업, 시간 미정 수업은 데이터에서 제거하지 않고 카운트와 하단 안내(`"주말 수업 N건 · 전체 시간표 보기"`)로 보존해 S03 전체 시간표로 이동한다.
  - 크기 축소 시(`WeeklyTimetableSizeTier.COMPACT`) 5열 격자 대신 오늘의 수업 요약 + `"열기 ›"` 대체 레이아웃으로 전환해 겹침을 방지한다.
- **클릭 액션 및 딥링크 확장:**
  - 수업 블록 클릭 → 기존 `WidgetDeepLinkRequest.ClassDetail` (S04 수업 상세).
  - 위젯 헤더·여백·하단 이동 클릭 → 신규 `WidgetDeepLinkRequest.Timetable` (S03 시간표).
  - `WidgetActionFactory`, `WidgetDeepLinkHandler`, `AuthenticatedNavHost`에 최소한으로 확장하며, 학번·토큰·비밀번호·과제 원문 없이 소유자 해시(`ownerKey`)와 학기 ID 검증을 유지했다.

## 4. 설정 · 딥링크 · 갱신 · 개인정보 계약 검증

- **다중 위젯 갱신 (`GlanceWidgetRefreshRequester`):** `SsuScheduleWidget`과 `SsuWeeklyTimetableWidget` 모두 `updateAll()`로 갱신한다. S08 테마·마감 기준 저장(`SaveAppPreferencesUseCase`) 및 표시 설정 저장 시 두 위젯이 함께 갱신된다.
- **한 종류 삭제 시 주기 작업 보호 (`WidgetInstanceChecker`):** `SsuScheduleWidgetReceiver.onDisabled()`, `SsuWeeklyTimetableWidgetReceiver.onDisabled()`, `SsuScheduleApplication.hasInstalledWidgets()` 모두 두 위젯의 설치 ID를 통합 확인하므로, 한 위젯만 삭제해도 다른 위젯이 남아 있으면 WorkManager 15분 주기 작업이 해제되지 않는다.
- **개인정보 격리 및 마스킹:** 두 위젯 모두 렌더링 직전 `isScopeStillValid()` 재검증을 수행하며, 로그아웃 시 `LoginRequired`로 즉시 전환된다. 모든 신규 UI 상태·블록·딥링크 모델의 `toString()`을 마스킹했다.
- **아키텍처 경계:** `feature/widget`이 `app`이나 네트워크 어댑터를 역참조하지 않음을 기존 경계 테스트로 검증했다.

## 5. 테스트 및 실기기 결과

### 자동 검증 통과

| 항목 | 명령 | 결과 |
|---|---|---|
| 단위 테스트 | `:app:testDebugUnitTest` | 통과 (385개 테스트 전체 성공, 신규 `WeeklyTimetableWidgetMapperTest`, `WidgetV3ThemeAndHealthBarTest` 포함) |
| 디버그 APK 빌드 | `:app:assembleDebug` | 통과 |
| 계측 테스트 APK 빌드 | `:app:assembleDebugAndroidTest` | 통과 (`SsuScheduleWidgetIntegrationTest`에 주간 시간표 위젯 독립 등록·미로그인 검증 추가) |
| Android Lint | `:app:lintDebug` | 통과 |
| 패치 공백/줄끝 검사 | `git diff --check` | 통과 |

### 실기기 / 에뮬레이터 미검증 항목

현재 작업 환경에 연결된 Android 실기기 또는 실행 중인 에뮬레이터(`adb devices` 0대)가 없어 다음 항목은 실기기에서 직접 검증하지 못했다.

- 실제 Android 런처(Pixel Launcher / One UI 등)에 요약 위젯과 주간 시간표 위젯을 동시 설치한 시각 렌더링 확인
- 런처 위젯 크기 조절(소형·중형·대형, 370×430dp 및 축소 크기)과 시스템 글꼴 확대 시 텍스트 잘림·줄바꿈 확인
- 실제 기기 재부팅, 날짜/시간 변경, 백그라운드 WorkManager 15분 주기 갱신 동작
- 실제 런처에서 두 위젯 클릭을 통한 S03/S04/S05/S06 콜드/웜 스타트 딥링크 전환 및 계측 테스트 실행(`connectedDebugAndroidTest`)

## 6. 미해결 항목

- 실기기/에뮬레이터 연결 환경에서의 런처 2종 동시 설치·크기 조절·글꼴 확대·Light/Dark 전환·계측 테스트(`connectedDebugAndroidTest`) 최종 시각 검증 필요.
- WorkManager 15분 주기 갱신의 OS Doze/배터리 최적화 지연 제약은 기존 정책과 동일하게 유지된다.
