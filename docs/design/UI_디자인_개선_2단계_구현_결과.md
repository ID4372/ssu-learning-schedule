# UI 디자인 개선 2단계 — 공통 디자인 시스템 및 S02 구현 결과

기준: 2026-11-23 · `m5-ui-polish` / `ID4372/m5-ui-polish` · HEAD와 fetch 후 origin/main 모두 `e31445d06cb6f877bd440223346bdaf0d0b475ff` (M5.1~M5.3 통합).

## 1. 범위와 보존

시작한 기본 작업 디렉터리는 `m5-ui-layout-v3`였으나 모든 수정은 요청된 별도 `m5-ui-polish`에서 수행했다. 해당 워크트리의 기존 미추적 `docs/design/` 진단 보고서·기존 PNG·SVG·재현 자료를 보존했다. main 초기화/파일 삭제/PR 병합은 하지 않았다. ViewModel, Repository, Room, LMS Gateway, navigation 및 위젯 코드는 수정하지 않았다.

공통 Theme 변경에 따른 색상/글자 역할은 다른 Compose 화면에도 상속된다. S03/S05/S09의 레이아웃·흐름을 개편하거나 위젯 팔레트를 확산 적용하지 않았다.

## 2. 실제 변경 파일

기존 파일 수정:
- `app/src/main/java/kr/ac/ssu/learningschedule/app/theme/Theme.kt`
- `app/src/main/java/kr/ac/ssu/learningschedule/app/home/presentation/HomeScreen.kt`
- `app/src/main/java/kr/ac/ssu/learningschedule/app/home/presentation/HomeClasses.kt`
- `app/src/main/java/kr/ac/ssu/learningschedule/app/home/presentation/HomeLearning.kt`
- `app/src/main/java/kr/ac/ssu/learningschedule/app/home/presentation/RecentNotices.kt`

추가:
- `app/src/main/java/kr/ac/ssu/learningschedule/core/ui/design/DesignTokens.kt`
- `app/src/main/java/kr/ac/ssu/learningschedule/core/ui/design/PlannerComponents.kt`
- `app/src/androidTest/java/kr/ac/ssu/learningschedule/app/home/HomePolishUiTest.kt`
- `app/src/androidTest/java/kr/ac/ssu/learningschedule/feature/timetable/HomePolishNavigationTest.kt`
- 본 결과 문서와 `docs/design/evidence/ui-polish/` 검증 로그·캡처.

## 3. 공통 디자인 토큰

- 진단 4.1의 청록/중립 Light/Dark Material 3 색상 역할을 명시. Light primary `#006874`, Dark primary `#80D5DD`. 동적 색상·신규 의존성 없음.
- `SsuScheduleTheme` 안에서 `LocalPlannerColors`를 제공한다. warning/success/info의 전경·바탕·컨테이너 전경과 과목 6색 쌍을 분리. 과목 색은 재사용 토큰만 준비했고 임의 이름 해시/도메인 ID/영속 슬롯을 만들지 않았다.
- Typography는 시스템 Sans Serif, 28/36·22/30·18/26·16/24·14/22·12/18sp 계층. 버튼 14/20, 상태 12/18, labelSmall 12/16, letterSpacing 0sp. 미사용 display/headlineLarge/Medium은 M3 기본값 유지.
- Spacing 4/8/12/16/24/32dp. 홈 바깥 16, 카드 안쪽 16, 카드 사이 12, 섹션 위 24(간격+제목 padding).
- 반경 배지 6/시간표 8/컨트롤 12/카드 16/강조 카드 20dp. 고정 높이 대신 최소 48dp 터치 영역과 내용 높이를 사용.
- `PlannerCard`, `SectionHeader`, `StatusBadge`, `StatusMessage`, `EmptyState`, `DeadlineBadge`를 추가. 클릭 카드에는 `outline`, 강조 카드에는 `primary` 경계를 사용해 선택 영역을 명확히 했다. 정적 카드는 진단안의 outlineVariant를 사용.
- 마감은 정확한 Instant 차이로 0~24h warning, 24h 초과~72h info, 그 이후 neutral. 지난/없음은 neutral이며 완료/미제출로 해석하지 않는다. 기존 정렬/포함 정책과 KST 절대 마감 시각은 유지.

## 4. S02 변경 전후

| 항목 | 이전 | 개선 |
|---|---|---|
| 선택 학기 | 일반 본문 한 줄 | 작은 라벨+22sp 선택 학기 |
| 현재 수업 | 조회 안내 뒤, 내용 폭 카드 | 학기 바로 아래, 전체 폭 청록 강조 카드 |
| 다음 수업 | 현재 수업과 동일 표현 | 별도 제목과 중립 카드, ‘오늘 예정’ 표시 |
| 학습 | 과목/항목/버튼의 반복 | 제목→과목·유형→마감 배지·절대 시각, 전체 카드 상세 이동 |
| 조회 상태 | 핵심 일정 앞에 긴 안내 | 관련 섹션의 상태 패널·작은 출처/성공 시각 |
| 최근 공지 | 학습과 경계 약함 | heading이 있는 독립 섹션, 기존 원문 실행 유지 |
| 이동 | Outlined 버튼 반복 | 재조회 경로 Outlined, 전체 목록 이동 TextButton |

시간표 `lastSuccess`는 ISO Instant일 때만 기존 KST formatter로 변환한다. 알 수 없는 값은 원본 문자열과 ‘원본 표기 · 시간대 확인 필요’를 표시한다. 시각 원본/Room/성공 메타데이터를 수정하지 않는다. 성공 시각은 재평가 시각으로 치환하지 않는다.

통합 새로고침을 새로 만들지 않았다. 시간표는 ‘주간 시간표 보기’로 재조회 경로를 안내하고, 학습은 전체 일정에서 재조회하며, 최근 공지는 기존 새로고침 버튼을 유지한다. 정상 0건·미조회·로딩·실패·부분 성공 문구와 캐시/마지막 성공 시각을 유지한다.

## 5. Light/Dark·작은 화면·큰 글씨·접근성

S02 실제 AuthenticatedNavHost 캡처를 확인했다. 선택 학기와 현재 수업이 첫 화면에 표시되고, 현재 수업 3건은 모두 원래 key를 유지했다. Light/Dark에서 청록 강조와 중립 배경이 적용된다. 320dp·1.3/1.5/2.0배에서 세 번째 수업·시간표 이동·공지 전체 보기까지 스크롤 접근 검증이 통과했다. 하단 탭이 차지하는 영역은 본문에서 제외되고 마지막 버튼에 접근할 수 있었다. 2.0배에서는 기존 하단 탭 라벨이 여러 줄로 감겨 읽기 밀도가 높아지는 점이 남는다.

| 기존 Light (동일 fixture·해상도) | 개선 Light | 개선 Dark |
|---|---|---|
| ![기존](evidence/ui-design/S02-home-light.png) | ![개선 Light](evidence/ui-polish/S02-home-light.png) | ![개선 Dark](evidence/ui-polish/S02-home-dark.png) |

[320dp·2.0배 상단](evidence/ui-polish/S02-320-font-2.0-top.png) · [하단과 공지 이동](evidence/ui-polish/S02-320-font-2.0-bottom.png) · [Dark 하단](evidence/ui-polish/S02-home-dark-bottom.png).

기존 화면에서는 조회 안내·성공 시각 뒤에 현재 수업이 나타났으나 개선 화면에서는 선택 학기 다음에 현재 수업이 바로 노출된다. 기존 성공 시각은 실행마다 달라 픽셀 동일성 비교 대상에서 제외한다. 본문/시스템 inset 처리 방식과 촬영 해상도는 기존 재현 기록을 따랐다.

- 원본과 같은 API 36 Pixel_8_Pro 합성 fixture·KST 고정 수업 시계로 비교한다. 실제 학교 계정·학교 원본 값의 검증을 의미하지 않는다.
- 320dp 본문 폭, fontScale 1.3/1.5/2.0과 Light/Dark 변형을 계측한다. LocalDensity를 통한 앱 글자 배율이며 OS 전체 설정/실기기 검증과 구별한다.
- 공통 제목 heading, 카드 클릭 action label, 텍스트가 의미를 전달하고 장식 아이콘은 중복 낭독하지 않는 구조, 상태 메시지 Polite liveRegion을 적용했다. 초 단위 마감 배지에는 liveRegion을 두지 않았다.
- 팔레트 불투명 쌍 계산은 기존 [대비 검산](evidence/palette-contrast.md)의 값을 따른다. 실제 기기 색상/안티앨리어싱 대비 및 TalkBack 음성·초점 순서는 별도 수동 검증이 필요하다.

## 6. 회귀 및 자동 검증

| 검증 | 결과 |
|---|---|
| `:app:testDebugUnitTest` | 331건, 실패/오류/건너뜀 0 |
| `:app:assembleDebug` | 성공 |
| `:app:assembleDebugAndroidTest` | 성공 (추가 테스트 포함) |
| `:app:lintDebug` | 성공, 오류 0·경고 39·hint 1 |
| `git diff --check` | 통과 |
| S02 관련 계측 | 고유 29건 검증 완료: 기존/내비게이션 25건 통과, 수정한 추가 테스트 4건 재실행 통과 |

[앱 최종 Gradle 로그](evidence/ui-polish/build-polish-review.log), [테스트 데이터 수정 후 APK/Lint 로그](evidence/ui-polish/build-polish-testfix-retry.log), [단위 테스트 집계](evidence/ui-polish/unit-test-summary.json).

계측 세부 결과:

| 클래스 | 결과 및 확인 계약 |
|---|---|
| HomePolishNavigationTest | 5/5: Light/Dark, 320dp 1.3/1.5/2.0, S04/S07 이동 및 마지막 버튼 접근 |
| HomeClassesUiTest | 7/7: 복수 현재/다음, 정확한 수업 key, 경계/재개, 미조회·정상 없음, 상세 링크 정책 |
| NoticeLinksHomeUiTest | 5/5: 원문 정확한 URL, 외부 실행 실패·재시도, 새로고침/목록, 로딩·0건·실패, 큰 글씨 |
| LearningNavigationUiTest | 8/8: S02→S06 및 복귀, S05, 필터, 비교 조회 후 상세 복구, 학기/인증 변경 격리, 외부 실행 실패 |
| HomePolishUiTest (수정 후) | 4/4: 긴 제목·2.0배 전체 카드 실제 중앙 터치 및 원래 entry 콜백, 48dp 이상 영역·클릭 레이블, 24/72h 경계, 로딩·부분·실패·정상 0건, KST/fallback |

[첫 전체 실행](evidence/ui-polish/instrumentation-final.log)은 29건 중 28건 통과, 추가 테스트 1건 실패였다. 원인은 테스트 fixture의 `source` 식별자가 기존 `assignment:양의정수` 규칙을 충족하지 않은 것이며 앱이 안전하게 상세를 비활성화한 결과였다. fixture만 `assignment:10`으로 고친 뒤 [추가 4건 재실행](evidence/ui-polish/instrumentation-testfix.log)이 모두 통과했다. 이후 앱 소스 변경은 없다. 이전 저메모리 AVD의 결과 없는 종료도 [초기 실행 로그](evidence/ui-polish/instrumentation-initial.log)에 보존했다. 테스트 APK 재빌드 명령은 PowerShell의 인자 분리로 한 번 실패했으며 인자를 전체 따옴표 처리해 재실행 성공했다.

추가 콘텐츠 캡처: [긴 제목·Dark·320dp·2.0배](evidence/ui-polish/S02-learning-long-dark-font-2.0.png), [학습 실패](evidence/ui-polish/S02-learning-failure.png), [학습 정상 0건](evidence/ui-polish/S02-learning-empty.png). 이 세 장은 HomeLearning 단독 콘텐츠 캡처이며 앱바·하단 탭을 포함한 전체 S02 캡처와 구별한다. 전체 홈 비교 fixture는 시간표·공지를 주입하며 학습 인증 상태는 해당 fixture에 묶여 있지 않아 ‘학기를 선택해 주세요’가 표시될 수 있다. 학습 정상 데이터와 실제 앱 내 상세/복구 계약은 별도 HomePolishUiTest와 LearningNavigationUiTest로 검증했다.

Gradle/Kotlin 버전 지원 예고, 기존 테스트 컴파일 경고, D8 Kotlin metadata rewriting 경고가 발생했다. 작업 성공과 별개로 기록하며 이번 UI 범위에서 빌드 도구를 업그레이드하지 않았다.

## 7. 진단안과 일치 및 재사용

진단 4.1~4.3 팔레트/글자/간격과 4.6 마감 표시 임계값을 적용했다. 첫 화면의 현재 수업 우선순위와 원본 한계 안내 보존을 반영했다. 클릭 카드 경계는 실제 터치 범위를 드러내기 위해 일반 장식 경계보다 강한 outline을 사용했다.

S03/S05에는 카드·섹션 heading·상태·빈 상태·마감 배지·과목색 토큰을 재사용할 수 있다. S09는 Glance이므로 Compose 컴포넌트를 직접 재사용하지 못하고 의미 색상/표현 규칙을 별도 어댑터로 대응해야 한다. 기존 위젯의 포함 범위와 168시간 정책은 이번에 변경하지 않았다.

## 8. 남은 위험

- 공통 Theme는 다른 Compose 화면의 외형에도 영향을 준다. 전 화면 레이아웃 확산 및 전체 시각 회귀는 후속 검토 대상이다.
- 하단 내비게이션의 기존 문자 아이콘을 유지했다. 이번 요청의 기존 내비게이션 보존/공통 토큰·S02 범위를 우선했으며 아이콘 전환은 별도 검토가 필요하다.
- 시간표 UiState에는 별도 실패 enum이 없어 기존 문구로 오류 톤을 분류한다. 원본 상태 문구는 그대로 유지하며 상태 모델 변경은 하지 않았다.
- 실제 학교 원본 대조·실기기·TalkBack 음성·OS 전체 글꼴 설정은 미검증이다.
- 과목색 토큰의 화면별 배정, 위젯 테마 통일, S03/S05/S09 전체 개편은 수행하지 않았다.
