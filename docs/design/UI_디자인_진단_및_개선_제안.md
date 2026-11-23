# UI 디자인 진단 및 개선 제안 — 1단계

작성일: 2026-11-23 (KST) · 상태: **디자인 방향 검토용 제안, 구현 승인 전**

## 1. 결론과 범위

추천 컨셉은 **단정한 캠퍼스 플래너**다. 청록색으로 주요 행동과 현재 수업을 강조하고, 중립적인 바탕에 과목별 파스텔 블록을 사용한다. 마감·오류·데이터 신뢰도는 텍스트와 아이콘을 함께 사용해 구분한다. 기존 탐색과 기능은 유지하고 정보의 크기·배치·표현을 통일한다.

가장 큰 문제는 다음 다섯 가지다.

1. **핵심 정보와 조회 안내의 위계가 약하다.** S02 상단에 학기 연결·조회 상태·원본 주의문이 먼저 나오며, 학습 요약도 일반 텍스트와 상세 버튼의 반복이다.
2. **시간표를 한눈에 읽기 어렵다.** S03 모든 블록이 `secondaryContainer`이고 기본 lane 폭 168dp, 시간축 64dp다. 겹침을 안전하게 표시하지만 가로 탐색량이 크다.
3. **마감 시각과 정보 상태가 시각적으로 분리되지 않는다.** S05 카드에서 과목·유형·제목·마감 상태·시각·조회 시각이 세로로 이어진다. 예정/지난/미확정은 구분하지만 공통 배지 규칙이 없다.
4. **앱과 위젯의 테마가 별도로 정의되어 있다.** 앱은 색상 3개와 기본 `Typography()`만 설정한다. 실행 화면에서도 청록색 행동과 기본 보라색 계열 카드·선택 바탕이 섞인다. 위젯은 별도 팔레트와 10~12sp 중심 텍스트를 사용한다. 작은 위젯의 정보량과 큰 글씨 수용 가능성이 큰 위험이다.
5. **공통 인터랙션의 시각적 언어가 미완성이다.** 하단 탭 아이콘은 `title.take(1)` 문자다. 카드 전체 선택과 별도 상세 버튼이 혼재하고, 여백·오류 안내·버튼 폭도 화면별로 다르다.

구현 순서는 **공통 토큰/내비게이션 → S02 → S03 → S05 → S09 → S01 → S04/S06 → S07 → S08**을 권장한다. S09 최소 크기 검증은 구현 순서와 별개로 초기에 수행한다. 이는 화면 개편 순위이며 기능 결함의 심각도 순위가 아니다.

이번 변경은 본 보고서와 진단 자료만 대상으로 한다. 전체 Compose 수정, Figma 원본 편집, 운영 데이터 조회, PR 생성·병합은 수행 범위에 포함하지 않는다. 5개 기능군·17개 논리 모듈·7개 도메인 모델 및 단일 Gradle `:app` 구조를 유지한다.

## 2. 기준과 확인 방법

- Worktree: `m5-ui-polish`, 브랜치: `ID4372/m5-ui-polish`.
- HEAD 및 `git fetch origin main` 후 `origin/main`: `e31445d06cb6f877bd440223346bdaf0d0b475ff`. M5.1 `b5993d2`, M5.2 `caeacd2`, M5.3 `e31445d` 포함. 시작 시 작업 트리 깨끗함.
- 필수 검토: [요구사항](../requirements/requirements.md), [IA](../ux/ia/IA_정보구조.md), [User Flow](../ux/user-flow/UserFlow_개발_기준본.md), [화면 목차](../ux/screen-specs/README.md), S01~S09 Markdown·PNG, [M5.1 추적 매트릭스](../verification/M5_1_요구사항_추적_매트릭스.md), `app/theme/Theme.kt`.
- 추가 검토: M5.1 회귀 기록, M5.3 학교 원본·보안 검증, 실제 앱 navigation·모든 화면과 하위 UI, Glance 렌더러·표시 매퍼·크기 정책·provider XML, 관련 계측 테스트.
- 버전은 오래된 빌드 안내보다 현재 `gradle/libs.versions.toml`과 `app/build.gradle.kts`를 기준으로 한다. Kotlin 2.4.0, Compose BOM 2025.06.01, Glance 1.1.1, Navigation 2.9.5. 라이브러리 업그레이드는 이 제안의 전제가 아니다.

### 2.1 Figma와 구현의 차이

[Figma 원본](https://www.figma.com/design/79rhrYhE0lCgZQRw2HJGi4)에 연결 도구로 접근했다. S01 `8:18`, S02 `9:30`, S03 `9:86`, S04 `9:138`, S05 `9:197`, S06 `9:249`, S07 `9:306`, S08 `9:361`, S09 `9:415` 메타데이터를 확인했다. S02는 현행 Figma 렌더도 내려받아 확인했다. 나머지 화면의 시각 검토에는 저장소 PNG를 사용했다. **전 화면의 최신 Figma 픽셀·폰트·색상·변수 일치까지 확인한 것은 아니다.**

원본은 각 페이지에 “디자인 시스템 미적용”이라고 명시한 저충실도 설계다. 따라서 회색 와이어프레임을 완성된 브랜드 팔레트로 해석하지 않는다. GitHub PNG는 앱 실행 캡처가 아니며 Figma 수정과 자동 동기화되지 않는다.

| 화면 | 설계와 현재 구현 대조 |
|---|---|
| S01 | 계정 입력·인증 흐름 유지. 구현에는 디버그 전용 화면 이동 미리보기와 세션 정리/취소 상태가 추가되어 있음 |
| S02 | 설계는 현재 수업부터 강조. 구현은 조회 범위·주의문이 앞섬. 설계의 통합 새로고침은 현재 없음; 최근 공지 새로고침만 홈에 있음 |
| S03 | 설계는 월~금 개요. 구현은 실제 토·일 수업과 겹침 lane, 누락 원본 목록, 수동 학기 연결을 제공. 이를 축소 과정에서 제거하면 안 됨 |
| S04 | 설계의 단순 정보 카드보다 원본 교시·해석 제한 안내가 많음. 운영 강좌 링크는 의도적으로 차단된 상태 |
| S05 | 과목·유형 필터와 마감순 규칙 유지. 설계의 정렬 선택 모양과 달리 실제 목록은 정렬 규칙 고정. 추가 강좌 비교 조회·부분 실패 안내 존재 |
| S06 | 원문 연결 외에 재조회·목록 복귀·세션/식별 검증 상태가 있음. 완료 상태를 만들어서는 안 됨 |
| S07 | 설계의 두 정렬 중 운영에서는 최신순만 가능. 명시적 마감 정보 미제공으로 마감 임박순 비활성 |
| S08 | 설계의 공통 저장 버튼과 달리 학기는 ‘학기 적용’, 위젯은 토글 변경 즉시 저장. 기존 저장 시점을 유지 |
| S09 | 설계는 크기별 배치 미정. 현재는 Responsive 3단계와 168시간 마감 창, 조건별 개수 제한·인증/학기/실패 분기까지 구현됨 |

![Figma S02 현재 원본 — 앱 실행 화면 아님](evidence/figma-S02-reference.png)

### 2.2 증거 수준

`코드`는 구현에서 확인한 구조/값, `설계`는 명세·Figma·저장소 PNG, `실행`은 에뮬레이터에서 직접 렌더한 합성 화면이다. 실행하지 않은 상태의 잘림·대비·TalkBack 동작은 **위험 또는 미검증**으로 표현한다. 기존 M5 테스트 통과 기록은 참고 근거이며 이번 디자인 검토에서 전체 회귀를 다시 통과했다는 뜻이 아니다. 실제 캡처 환경과 범위는 마지막 증거 기록에 정리한다.

## 3. 화면별 진단

### S02 홈 — P1, 최우선

- **계층/타이포:** `HomeScreen.kt` 상단의 선택 학기·u-SAINT 연결·조회 메시지·UTC 성공 시각이 같은 기본 Text로 배치됨. `HomeClassCards`도 주의문부터 시작한다. 제목만 `titleMedium`이고 과목·시간·강의실의 강조 차이가 작음.
- **여백/정렬/카드:** 화면 바깥 24dp, 항목 사이 12dp지만 현재·다음 카드에 `fillMaxWidth`가 없고 내용에 따라 폭이 달라질 수 있음. `HomeLearning`에는 카드 구획이 없어 과목/항목/유형/버튼이 다른 섹션과 섞여 보일 위험.
- **행동/탭:** 주간 시간표·학습 전체·항목 상세·공지 새로고침 버튼이 반복. 4개 하단 탭은 유지하되 문자 아이콘 교체 필요.
- **색상/다크/상태:** 대부분 Material 기본 전경/카드. 현재 수업을 강조하는 전용 역할 없음. 원본 경고와 일시 실패, 정상 없음의 시각 표현을 분리해야 함. 다크 토큰은 존재하나 전체 상태의 실측 대비 미검증.
- **큰 글씨/접근성/위젯:** 세로 스크롤은 있음. 섹션 heading 의미와 오류 공지 규칙이 공통화되지 않음. 홈·위젯의 ‘현재/다음/마감’ 순서는 같지만 카드·글자·시간 형식이 다름.
- **개선:** 현재 수업 카드 → 다음 수업 → 예정 마감 최대 3건 → 최근 공지 최대 3건. 조회 범위와 원본 제한은 읽을 수 있는 별도 정보 블록으로 유지. 오류가 있으면 관련 섹션 바로 위에 표시.

### S03 주간 시간표 — P1

- **계층/여백:** 학기·범위·상태·버튼·UTC 시각·긴 주의문 뒤에 그리드가 나옴. 수동 연결 폼은 아래에 있으나 일반 조회 정보와 같은 간격으로 이어짐.
- **카드/색:** `WeeklyTimetableGrid.kt` 전체 수업 `secondaryContainer`. 서로 다른 과목·충돌 lane을 색으로 식별할 수 없음. 과목 색 토큰 도입 시 텍스트와 분반을 계속 표시해야 함.
- **정렬/타이포:** lane 168dp × fontScale, 분당 2dp × fontScale, 시간축 64dp, 헤더 40dp. 5일을 한 화면에 넣지 않는 구조로 가독성·겹침 접근을 확보함. 이를 임의로 좁히면 기존 계약을 깨뜨릴 위험.
- **행동/상태:** 상세 선택 설명과 병합 semantics, 불완전 원본 별도 카드가 이미 있음. 조회 실패를 빈 시간표로 치환하지 않아야 함. 로딩은 텍스트 중심이라 일관된 진행 표시가 필요.
- **다크/큰 글씨:** fontScale 확대 대응은 장점. 시간/강의실 1줄과 제목 2줄 제한은 긴 한글·짧은 수업에서 검증 필요. 시각 배치 최소 48분은 터치 영역 정책이며 실제 수업 시간으로 읽히지 않게 원래 시간 라벨 유지.
- **탭/위젯:** 공통 탭 사용. 과목별 색은 홈·상세에도 쓸 수 있지만 위젯에 안전한 과목 식별 근거가 없으면 중립색을 사용.
- **개선:** 조회 학기와 동작을 한 헤더로 묶고, 주의문을 구획화하며 기존 가로 스크롤·겹침·토/일·누락 목록·수동 연결을 유지. 고정 시간축/요일 헤더는 별도 탐색 검증 후 검토.

### S05 학습 일정 — P1

- **계층/카드:** `LiveLearningListScreen.kt`의 카드 순서는 과목→유형→제목→상태→절대 시각→상세 버튼→과목 조회 시각. 제목·마감보다 보조 정보가 먼저 오고 카드 높이가 큼.
- **여백/정렬:** 목록 16dp, 카드 16dp, 내부 6dp. 앱 24dp 화면과 차이. 필터는 Dropdown + FlowRow라 줄바꿈 가능하지만 과목 버튼의 긴 이름은 검증 필요.
- **색/버튼:** OutlinedCard와 TextButton. 상태 배지가 없어 예정/지난/미확정을 빠르게 훑기 어려움. 유효 식별자가 없는 항목의 안내는 계속 유지.
- **로딩/빈/실패:** `learning_status`, 진행 표시, 부분 실패·이전 캐시·필터 0건을 이미 분리함. 좋은 기능 계약이므로 문구·데이터 분기를 디자인 단순화 과정에서 합치지 않음.
- **다크/타이포/접근성:** M3 역할 사용 및 기존 1.5배 compact dark 계측이 있으나 전체 상태·2배 글씨 실측은 미완료. 제목·마감·메타데이터의 세 단계 스타일 필요.
- **탭/위젯:** 공통 탭 유지. 홈은 예정 최대 3건, 위젯은 168시간 창이므로 동일한 ‘임박’ 범위라고 안내하면 안 됨.
- **개선:** 제목→과목·유형→마감 배지+절대 시각→조회 정보. 기존 고정 정렬과 추가 강좌 비교 기능을 유지하고 전체 카드 선택으로 바꿀 경우 식별 검증·키보드·TalkBack 계약을 먼저 검증.

### S09 홈 위젯 — P1, 최소 크기는 선행 검증 게이트

- **계층/색/일관성:** `SsuScheduleWidget.kt`에 앱과 중복된 Light/Dark 팔레트가 있음. 주조색은 같지만 앱은 기본 surface, 위젯은 자체 surface. 헤더 11sp, 보조 10~11sp, 수업 제목 12sp, 상태 제목 15sp.
- **여백/카드:** 외곽 반경 16dp, 섹션 10dp, 바깥 10/12dp. 상태 화면은 14dp 고정. 작은 상태에서도 제목·상태·최대 3줄 안내·설정·시각이 쌓임.
- **목록/행동:** 다수 Text가 1줄이며 충돌 미리보기는 별도 줄. 작은 높이에서 실제 잘림은 미검증이나 정보량 충돌은 코드상 명확한 위험. 딥링크 선택 영역에 명시적 48dp 최소 높이가 없음. 일반 상태 화면에는 클릭 modifier가 없어 로그인/조회 안내를 눌러 앱에 들어가는 설계와 차이가 있음.
- **상태/다크:** 미로그인·학기 미선택·정상 빈 상태·미조회·실패·오래된 캐시가 별도 모델로 잘 분리됨. 다크 팔레트 있음. 이 분기는 유지하고 큰 글씨/밝은 배경 사진 위에서 런처 결과를 확인해야 함.
- **타이포/접근성:** 110×110dp에서 현재·다음·학습·시각과 독립 48dp 터치 영역을 모두 만족하기 어렵다. **글자를 더 줄여서 해결하지 않는다.** 허용 최소 크기 변경 또는 요약/추가 진입 방식은 기능·런처 정책 결정이 필요하므로 별도 승인 대상으로 둔다.
- **탭:** 앱 하단 탭은 해당 없음. 상세/목록 딥링크가 위젯의 탐색 수단이다.

### S01 로그인 — P2

- **계층/타이포:** 화면 제목 ‘학교 계정 로그인’도 기본 Text라 제품명·설명·폼의 위계가 약함. 24dp 외곽/16dp 간격은 비교적 일관적.
- **필드/행동:** 입력은 전체 폭, 로그인 버튼은 내용 폭. 비밀번호 가림, 바쁜 상태 차단, 인증 요청/정리 상태, 취소와 정리 재시도가 이미 구현됨. 주요 로그인은 전체 폭 48dp 이상 높이로 강조.
- **색/상태:** 오류도 일반 Text여서 안내와 구분이 약함. 오류 위치·liveRegion과 입력 지원 문구를 설계하되 서버 인증 실패를 학번/비밀번호 중 특정 필드 오류라고 추정하지 않음.
- **큰 글씨/다크:** 스크롤 있음. IME·작은 높이·2배 글씨에서 버튼 접근과 포커스 순서 미검증. 탭·카드 목록·위젯 표시 해당 없음. 다크는 공통 테마에 의존.
- **유지:** 비밀번호 `remember`만 사용, ON_STOP·제출 시 삭제, 저장·로깅 금지. 디버그 미리보기는 실제 데이터 화면으로 평가하지 않음. 자동 로그인/비밀번호 표시 토글은 별도 기능 제안 없이 추가하지 않음.

### S04 수업 상세 — P2

- **계층/정렬:** `headlineSmall` 제목은 좋으나 학기·요일·시간·교시·원문 시각·강의실·주의문이 12dp 간격으로 동일하게 이어짐. 24dp 외곽과 세로 스크롤 있음.
- **카드/타이포/버튼:** 과목 제목 아래 시간·강의실을 16sp 정보 카드로 묶고 교시 원문·출처 제한은 별도 메타데이터 구획. LMS 버튼은 비활성 사유를 바로 옆/아래에 유지.
- **색/상태/다크:** 링크 없음·브라우저 실패·선택 무효 메시지의 역할 분리 필요. 현재 운영 링크 차단을 디자인 결함으로 판단하거나 임의 활성화하지 않음. 공통 테마 다크 외 실측 미검증.
- **접근성/탭/위젯:** 상단 ‘뒤로’ 텍스트와 하단 탭은 현재 구조 유지, 아이콘과 명칭 통일. 홈/시간표/위젯 진입에 따른 Back·선택 문맥 회귀 필요. 큰 글씨에서 긴 과목/원문 시각의 줄바꿈 확인.

### S06 학습 항목 상세 — P2

- **계층/여백:** `LearningDetailScreen.kt`는 상태 메시지가 제목 앞. 제목은 headlineSmall이나 핵심 마감이 기본 Text. 24dp 외곽/12dp 간격, 스크롤 지원.
- **카드/버튼:** 제목·과목·유형, 마감 패널, LMS 행동, 조회/원문 제한 순으로 묶음. 재조회·목록 복귀도 유지. 고정 하단 CTA 도입 없이 현재 스크롤 내 행동을 우선 정돈.
- **색/상태/다크:** 오류 배너와 마감 배지는 별도 역할. ‘지난 마감’은 미제출/실패가 아님. 링크 클릭 직전 `linkForClick` 재검증은 보존. 다크·2배 글씨는 실측 미검증.
- **접근성/탭/위젯:** 상세 제목/마감을 heading·읽기 순서로 연결. 연관 수업은 원본 근거가 있을 때만 노출. 목록·홈 origin과 위젯 콜드 스타트 복귀 유지.

### S07 공지 — P2

- **계층/정렬/목록:** 16dp 외곽, 카드 16dp/8dp 간격. 제목 titleMedium은 있지만 상단 출처·분야·정렬 칩·페이지·갱신·버튼·결과 수가 길어 목록 진입을 늦춤.
- **색/타이포/행동:** 출처·게시일·분야는 bodySmall/Medium으로 묶고 제목 16sp Medium을 우선. 외부 열기 아이콘+라벨 사용. `NoticeLinkCard`는 URL이 없어도 클릭 카드가 남으므로 비활성 표현/사유를 일치시켜야 함.
- **상태:** 분야 조회 실패와 목록 조회 실패를 독립 표시하고 원본 출처·현재 페이지 범위를 유지. 비활성 마감 임박순을 ‘준비 중’만으로 표현하면 곧 지원될 기능처럼 보일 수 있으므로 원본 마감 미제공 사유와 연결.
- **다크/큰 글씨/탭/위젯:** 공통 다크와 탭 사용. 제목 제한 없이 긴 문장 줄바꿈 확인. 로딩/실패에 liveRegion이 있는 점 유지. 공지는 위젯에 추가하지 않음.

### S08 설정 — P3

- **계층/여백:** 외곽 24dp·섹션 사이 20dp·Divider. 학기 영역은 기본 제목, 위젯 영역만 titleMedium+heading이라 동등한 설정 그룹의 표현이 다름.
- **목록/컨트롤:** 학기 RadioButton 옆 기간·선택 불가 안내, 위젯 Switch 오른쪽 배치는 합리적. 학기 행 전체 선택/`selectableGroup`을 검토하고 라디오와 행이 중복 포커스를 만들지 않게 설계.
- **색/상태:** 위젯 오류·저장·최소 1종 유지 semantics는 이미 구현됨. 계정/조회 학기/홈 위젯 세 그룹 제목 통일, 로그아웃은 error 역할 텍스트와 제거 대상 설명으로 구분.
- **다크/큰 글씨/행동:** Switch 앞 설명은 weight로 줄바꿈 가능. 큰 글씨에서 라디오 옆 Column의 폭·기간 긴 문자열 검증 필요. 학기 적용과 위젯 즉시 저장을 명시하고 공통 저장 버튼을 새로 만들지 않음.
- **탭/일관성:** 설정에서 하단 탭은 현재 숨김; 유지. 위젯 표시 종류와 실제 위젯 상태 명칭을 맞춤.

## 4. 공통 디자인 시스템 제안

### 4.1 색상 역할 — 고정 Light/Dark, 동적 색상은 보류

청록은 학업/생산성 맥락에 적합하고 기존 인지도도 보존할 수 있어 유지한다. Dark primary는 기존 `#4FD8EB`보다 채도를 낮춘 `#80D5DD`를 제안한다. 앱 전체·위젯 모두 같은 역할 값을 사용한다. 이번에는 dynamic color를 추가하지 않는다. 아래 값은 **제안 토큰**이며 Theme.kt에 적용한 값이 아니다.

| Material/확장 역할 | Light | Dark | 사용 |
|---|---|---|---|
| primary / onPrimary | `#006874` / `#FFFFFF` | `#80D5DD` / `#00363D` | 주요 버튼·선택 강조 |
| primaryContainer / onPrimaryContainer | `#D4F3F5` / `#00363D` | `#004F58` / `#D4F3F5` | 현재 수업·선택된 탐색 |
| secondary / onSecondary | `#4A6267` / `#FFFFFF` | `#B1CBD0` / `#1C3439` | 보조 행동 |
| secondaryContainer / onSecondaryContainer | `#D0E7EB` / `#102F34` | `#344C51` / `#D0E7EB` | 선택 칩 |
| tertiary / onTertiary | `#525E91` / `#FFFFFF` | `#BBC5F8` / `#242F60` | 제한적인 보조 강조 |
| tertiaryContainer / onTertiaryContainer | `#DFE2FF` / `#111A44` | `#3B4778` / `#DFE2FF` | 보조 강조 바탕 |
| background / onBackground | `#F6F8F9` / `#182124` | `#101719` / `#E0E8EA` | Scaffold 바탕 |
| surface / onSurface | `#FFFFFF` / `#182124` | `#101719` / `#E0E8EA` | 기본 표면·본문 |
| surfaceContainerLow | `#F0F4F5` | `#182123` | 카드/설정 구획 |
| surfaceContainer | `#E9EFF1` | `#1D282B` | 팝업/내비게이션 |
| surfaceContainerHigh | `#E1E9EC` | `#283438` | 상위 레이어 |
| surfaceContainerLowest / Highest | `#FFFFFF` / `#DAE3E6` | `#0B1113` / `#334044` | 표면 단계 완결 |
| surfaceVariant / onSurfaceVariant | `#E1E9EC` / `#46565C` | `#283438` / `#B9C9CF` | Glance 보조 표면·메타데이터 |
| outline / outlineVariant | `#6B7B81` / `#C1CDD1` | `#89999F` / `#3E4E54` | 필드·구획 경계 |
| error / onError | `#BA1A1A` / `#FFFFFF` | `#FFB4AB` / `#690005` | 실패·유효성 오류 |
| errorContainer / onErrorContainer | `#FFDAD6` / `#410002` | `#93000A` / `#FFDAD6` | 실패 배너 |
| warning / onWarningContainer / warningContainer | `#805600` / `#3E2B00` / `#FFF0CE` | `#F5C86A` / `#FFE3A3` / `#493500` | 부분 실패·24시간 이내 마감 |
| success / onSuccessContainer / successContainer | `#236747` / `#123C29` / `#D8F2E2` | `#9BD8B5` / `#C0EED2` / `#173D2B` | 조회 성공 피드백 |
| info / onInfoContainer / infoContainer | `#245C8E` / `#123D63` / `#DFEEFF` | `#A6CDFF` / `#D0E4FF` / `#173C60` | 원본·조회 범위 안내 |
| inverseSurface / inverseOnSurface / inversePrimary | `#283438` / `#F0F4F5` / `#80D5DD` | `#E0E8EA` / `#182124` / `#006874` | Snackbar |
| surfaceTint / scrim | `#006874` / `#000000` | `#80D5DD` / `#000000` | M3 표면·모달 |

`warning/success/info`의 기본 전경은 surface 위 아이콘·텍스트에 사용하며 컨테이너 안에는 반드시 해당 `on…Container`를 쓴다. success는 **조회 성공**만 의미하며 학습 완료/출석 인정에 사용하지 않는다. outlineVariant는 장식 구분선 전용이고 필수 입력 경계는 outline을 쓴다. disabled는 M3 기본 알파를 따르되 비활성 사유를 별도 읽을 수 있는 텍스트로 제공한다.

대비 목표는 일반 텍스트 4.5:1 이상, 큰 글씨 3:1 이상, 필수 컨트롤/선택 윤곽 3:1 이상이다. 제안 팔레트의 정확한 쌍별 계산은 [대비 검산](evidence/palette-contrast.md)에 기록한다. 계산 통과는 실제 기기/알파 합성/배경 이미지/안티앨리어싱 검증을 대신하지 않는다.

### 4.2 Typography

기본은 **Android 시스템 Sans Serif + 한국어 시스템 폴백**을 사용한다. Compose는 `FontFamily.SansSerif`, Glance는 플랫폼 sans를 따른다. 폰트 다운로드·패키지 증가 없이 한국어 글꼴 배율과 시스템 동작을 우선한다. 커스텀 Pretendard/Noto Sans KR 번들은 이번 권장안에 포함하지 않으며 채택 시 라이선스·용량·위젯 폴백을 별도 검토한다.

| M3 역할 | 크기/행간(sp) | 굵기 | 용도 |
|---|---|---|---|
| headlineSmall | 28 / 36 | SemiBold 600 | 로그인/상세의 핵심 제목 |
| titleLarge | 22 / 30 | SemiBold 600 | TopAppBar·주요 섹션 |
| titleMedium | 18 / 26 | Medium 500 | 현재 수업·학습 제목 |
| titleSmall | 16 / 24 | Medium 500 | 카드 제목·필터 그룹 |
| bodyLarge | 16 / 24 | Regular 400 | 본문·필드·중요 시각 |
| bodyMedium | 14 / 22 | Regular 400 | 과목·보조 설명 |
| bodySmall | 12 / 18 | Regular 400 | 출처·마지막 성공 시각 |
| labelLarge | 14 / 20 | Medium 500 | 버튼·칩 |
| labelMedium | 12 / 18 | Medium 500 | 상태 배지·탭 라벨 |
| labelSmall | 12 / 16 | Medium 500 | 시간표 보조 정보 |

미사용 display/headlineLarge/Medium 역할은 M3 기본값을 유지하되 실제 화면에서 임의 사용하지 않는다. 한글 본문 letterSpacing은 0sp를 시작값으로 삼고 영문/숫자 혼합을 확인한다. 앱 글씨는 sp, 박스는 최소 높이와 내용 높이로 구성한다. 긴 제목은 카드 2줄 이상, 상세는 제한 없이 줄바꿈한다. 날짜/마감의 핵심 값은 ellipsis로 숨기지 않는다. 1.0/1.3/1.5/2.0 배율에서 검증한다.

위젯 권장치는 제목 14/16sp, 항목 14sp, 보조/갱신 12sp다. Glance의 행간·글꼴 적용은 Compose와 동일하다고 가정하지 않는다. 작은 크기에서 안 맞으면 최소 크기/요약 정책을 해결해야 하며 10sp로 되돌려 수용했다고 판정하지 않는다.

### 4.3 Spacing·모양·표면

- 4dp 단위: `xs=4`, `sm=8`, `md=12`, `lg=16`, `xl=24`, `xxl=32`.
- 일반 화면 수평 16dp, 로그인/상세도 16dp로 통일하되 넓은 화면은 최대 본문 폭 600dp를 시작안으로 검토. 실제 Scaffold inset을 중복 적용하지 않음.
- 카드 padding 16dp, 카드 사이 12dp, 섹션 사이 24dp, 제목과 본문 사이 8dp, 메타데이터 사이 4dp. 동일 그룹은 baseline/start 정렬.
- shape: 배지 6dp, 시간표 블록 8dp, 필드/일반 버튼 12dp, 카드 16dp, 강조 카드/위젯 외곽 20dp 제안. 위젯 외곽은 플랫폼 반경·클리핑과 대조 후 결정.
- 일반 카드는 surface 또는 surfaceContainerLow + outlineVariant 1dp, 그림자 0dp. 현재 수업만 primaryContainer. 팝업의 M3 기본 elevation 유지. 시간표는 서로 인접한 블록의 경계를 outline 또는 과목 전경 스트립으로 확보.
- 48dp 이상 터치 영역을 원칙으로 하고 보이는 아이콘은 24dp. 칩은 시각 높이 32dp 이상, 주변 터치 영역 48dp 확보. 서로 다른 클릭 영역이 겹치지 않아야 함.

### 4.4 공통 컴포넌트 계약

| 제안 컴포넌트 | 표현 규칙 | 보존할 동작/상태 |
|---|---|---|
| `ScreenHeader` / `SectionHeader` | 제목·선택 학기·보조 행동의 크기 분리, heading semantics | 기존 TopAppBar·설정 진입·Back 흐름 |
| `PrimaryNavigation` | Home / CalendarViewWeek / Assignment / Campaign 계열 24dp 아이콘, 라벨 항상 표시, M3 선택 indicator | 홈·시간표·학습 일정·공지 4탭 및 현재 parent 결정 로직 |
| `ClassSummaryCard` | 현재/다음 라벨, 과목 18sp, 시간·강의실 14~16sp, 전체 폭 | 복수 현재/동시 다음 수업 모두 노출, 안전한 key일 때만 상세 |
| `LearningItemCard` | 제목→과목·유형→마감 배지/절대 시각→조회 정보, 전체 폭 | 정렬·필터·sourceKey/courseId 검증. 클릭 영역 변경 시 중복 버튼 제거 여부 별도 검증 |
| `DeadlineBadge` | 시계/경고 아이콘+명시적 상태, 최소 높이 24dp, padding 8×4dp | 마감 없음과 지난 마감 구분, 완료 상태 생성 금지 |
| `SourceInfoBlock` | info 역할, 출처·원본/추정 구분·조회 범위, 문구 줄바꿈 | M5.3 미확인 사실·페이지/수집 한계가 계속 읽혀야 함 |
| `SyncStatusBanner` | 제목+짧은 설명+가능한 기존 재시도 행동, 실패/부분 실패 역할 분리 | 범위별 실패·기존 캐시·성공 시각 보존, 원본 시각을 재평가 시각으로 치환 금지 |
| `EmptyState` | 아이콘 32dp+제목 16sp+설명 14sp, 불필요한 큰 일러스트 없음 | 정상 0건·필터 0건·미조회·실패·인증 필요를 분리 |
| `ActionButton` | 화면의 주 행동 Filled 1개, 재조회 Outlined, 보조 이동 Text; 최소 48dp, 로딩에도 라벨 유지 | 기존 enabled·중복 요청 차단·취소·재시도 콜백 |
| `FilterField` / `FilterChipGroup` | 과목/분야 필드 full width, 유형 FlowRow, 선택 체크 표시 | 로컬 필터·임시 공지 분야, 네트워크 조회와 구분 |
| `AccountTextField` | OutlinedTextField, 전체 폭, 기본 최소 높이 56dp, label 유지 | 비밀번호 비저장/가림/수명과 오류 분류 유지 |
| `SettingsGroup` / `SettingsRow` | 그룹 제목 18sp, 설명 14sp, 라디오/스위치와 읽기 순서 연결 | 최소 1종·즉시 저장·저장 실패 복구·학기 적용 시점 |

컴포넌트는 콜백과 표현 상태를 받으며 Repository·Room·LMS Gateway를 직접 참조하지 않는다. 오류 liveRegion은 의미 있는 상태 전환에서만 Polite로 알리고, 초 단위 시간 변경을 반복 낭독하지 않는다. 아이콘이 텍스트와 중복이면 장식으로 처리하고 아이콘 단독 버튼은 명확한 contentDescription을 제공한다. 카드 전체 선택을 도입할 때 읽기 병합이 내부 독립 행동을 숨기지 않도록 한다.

### 4.5 과목별 시간표 색상

| 슬롯 | Light 배경 / 전경 | Dark 배경 / 전경 |
|---|---|---|
| Teal | `#D4F3F5` / `#00363D` | `#004F58` / `#D4F3F5` |
| Blue | `#DCEBFF` / `#163E70` | `#163E70` / `#DCEBFF` |
| Violet | `#EAE2FF` / `#493178` | `#493178` / `#EAE2FF` |
| Rose | `#F9E0EA` / `#71334E` | `#71334E` / `#F9E0EA` |
| Amber | `#FAEDCD` / `#644B0B` | `#644B0B` / `#FAEDCD` |
| Sage | `#DFEEDB` / `#304D2A` | `#304D2A` / `#DFEEDB` |

색상은 구분을 돕는 보조 수단이다. 과목명·원본 분반·요일·시간·강의실을 계속 표시하고 충돌은 ‘겹침 N건’ 텍스트+아이콘과 별도 lane으로 구분한다. 테마에 따라 같은 슬롯을 대응시키며 수강 과목 수가 6개를 넘으면 색이 반복될 수 있음을 전제로 한다.

배정은 **표현 계층의 학기 내 과목 그룹**을 기준으로 한다. 동일 스냅샷의 `Subject` 참조 공유를 활용하고 현재 수집 범위 내 안정적인 순서로 슬롯을 부여한다. `Subject`에 ID를 추가하거나 이름만으로 서로 다른 과목을 합치지 않는다. 시간표 임시 묶음에는 ‘임시 과목 구분’ 안내 유지. 새로고침 후 영구 색상 유지 또는 앱↔위젯의 모든 과목 색상 일치는 현재 식별 계약으로 보장할 수 없다. 위젯에는 기본적으로 중립색을 사용하며 동일성을 안전하게 입증할 수 있을 때만 과목색을 연결한다. 영속 색상 설정은 별도 기능 제안이다.

### 4.6 학습 마감 긴급도

필터링·정렬·포함 기준은 기존 UseCase를 유지한다. 다음은 **새로운 표시 등급 제안**이며 제출 가능 여부나 학습 상태가 아니다.

| 조건 | 라벨/역할 | 표시 |
|---|---|---|
| `dueAt == null` | 마감일 정보 없음 · neutral | 물음표/정보 아이콘, 예정으로 추정 금지 |
| `dueAt < now` | 지난 마감 · neutral | 시계 아이콘. 오류/미제출/실패로 표현 금지 |
| `0 ≤ dueAt-now ≤ 24h` | 24시간 이내 마감 · warning | 경고 아이콘+절대 마감일시 |
| `24h < dueAt-now ≤ 72h` | 3일 이내 마감 · info | 시계 아이콘+절대 마감일시 |
| `dueAt-now > 72h` | 마감 예정 · neutral | 절대 마감일시 |

경계의 `dueAt == now`는 현재 목록의 예정 판정과 호환하도록 둔다. 위젯 후보는 기존 `now < dueAt ≤ now+168h`를 그대로 유지하므로 정확한 마감 순간 포함 여부가 앱과 다를 수 있다. 이것을 색상 개선 중 통일하지 않는다. 24/72시간 임계값은 사용자 디자인 검토로 확정한다. D-day만 단독 표시하지 않으며 앱은 기존 KST 절대값을 남긴다. 초 생략/상대 시간 추가는 표시 계약·테스트 검토 후 결정하고 원본 정밀도는 숨기지 않는다.

### 4.7 위젯 크기별 표시 규칙

`SizeMode.Responsive` 후보 크기와 분류 임계값을 구분한다. 현재 후보는 110×110 / 220×170 / 280×260dp, 분류는 width≥260 & height≥240이면 Large, width≥200 & height≥150이면 Medium, 나머지 Small이다. XML은 최초 최소 180×110dp, 리사이즈 최소 110×110dp, 목표 3×2 셀이다. 런처 셀 개수와 dp를 일대일로 단정하지 않는다.

| 단계 | 기존 학습 개수 계약 | 제안 배치 / 검증 조건 |
|---|---|---|
| Small | 학습만 1; 수업도 선택하고 활성 수업/충돌 있으면 0, 없으면 1 | 현재/다음 수업 우선·‘그 외 N개’·마지막 성공 시각 유지. 110×110에서 12/14sp와 독립 터치 영역 충족 여부 미확정. 출시 가능한 배치라고 간주하지 않음 |
| Medium | 학습만 2; 수업 활성 시 1, 없으면 2 | 수업 섹션→학습 섹션→시각, 제목 14~16sp/메타 12sp, 과목과 마감이 함께 읽혀야 함. 220×170도 최악 상태 높이 검증 필수 |
| Large | 학습만 4; 충돌 있으면 2, 활성 수업이면 3, 없으면 4 | 수업/학습 구획과 긴 제목 줄바꿈 확보. 충돌 수업 미리보기 최대 2건, 그 외 겹침 수 유지 |

모든 크기에서 비로그인에는 개인 정보가 없어야 하고 학기 미선택·미조회·정상 빈 상태·갱신 실패를 구분한다. 표시 종류가 꺼진 섹션은 없애되 남은 한 종류 설정을 보존한다. 갱신 실패 문구와 원본 성공 시각을 공간 때문에 제거하지 않는다. ‘그 외 N개’는 S05, 수업은 S04, 학습은 S06으로 기존 검증 경로를 사용한다. 공지·새로운 네트워크 새로고침 버튼·초 단위 갱신을 추가하지 않는다.

**크기 수용 게이트:** 현재 최소 크기에서 정보 보존·12sp 보조 글자·48dp 터치 영역을 동시에 만족하지 못하면 구현을 통과시키지 않는다. (A) 최소 resize 높이를 올리는 안과 (B) 작은 크기에 별도 요약/앱 진입 정책을 두는 안을 실제 런처 시안과 함께 별도 제안한다. 어느 안도 이번 문서만으로 승인된 기능 변경이 아니다. Glance는 Compose UI 컴포넌트를 그대로 재사용하지 않고 역할 색상·치수·표현 규칙을 별도 어댑터로 공유한다.

## 5. 핵심 화면의 구체적인 배치안

다음은 내용 순서 예시이며 실제 구현 캡처가 아니다. 새 데이터나 새로운 탐색 목적지를 추가하지 않는다.

![개선 방향 도식 — 앱 구현 결과 아님, 위젯 최소 크기 적합성 미확정](evidence/proposed-direction.svg)

| 화면 | 위에서 아래로 | 현재와 달라지는 핵심 |
|---|---|---|
| S02 | 앱바/설정 → 학기 → 관련 오류 → 현재 수업 강조 카드 → 다음 수업 → 학습 제목+전체 보기/최대 3건 → 최근 공지/최대 3건 → 출처·조회 범위 안내 → 기존 하단 탭 | 같은 크기의 안내 나열을 읽기 우선순위로 정리. 여러 현재/다음 수업은 모두 유지. 정상 상태의 상단 안내만 구획화하고 실패·신뢰도 제한은 가까이 유지 |
| S03 | 학기/기존 새로고침 → 상태·성공 시각 → 출처 안내 블록 → 요일/시간축/과목 컬러 블록 → 불완전 원본 목록 → 수동 연결 폼 → 탭 | 색상과 글자 계층부터 적용. 가로 스크롤·lane 계산·48분 시각 최소 길이를 우선 보존. 평일 5일 강제 축소는 제안하지 않음 |
| S05 | 학기/재조회/상태 → 과목/유형 필터 → 기존 정렬 설명 → 제목·과목·유형·마감 카드 → 추가 강좌 비교/수집 범위 안내 → 탭 | 마감 패널을 빠르게 스캔하게 정리. 기존 순서 안에서 지난/미확정의 배지와 구획을 구분. 가짜 정렬 메뉴·완료 체크박스 추가 금지 |
| S09 | 제품명/실패 상태 → 현재/다음 수업 → 마감 요약 → 그 외 N개 → 원본 성공 시각 | 앱과 동일한 색/글자 역할 사용. 항목 수·실패·시각·딥링크 보존을 전제로 크기 수용 여부 결정 |

원본 제한 문구를 접거나 줄이는 안은 ‘보기 좋게 숨기기’로 처리하지 않는다. 검증 미완료 사실·캐시 노후·수집 범위는 기본 화면에서 읽을 수 있어야 한다. 특히 시간표 요일 공식 원본 대조 미완료와 학습 영상 수집 한계는 M5.3 상태 그대로 유지한다.

## 6. 리소스·아이콘·폰트

- 사진·배경 일러스트·새 로고는 필요하지 않다. 기존 앱 런처 아이콘 변경은 범위 밖.
- Material Symbols의 Home, CalendarViewWeek, Assignment, Campaign, Settings, ArrowBack, Refresh, OpenInNew, Schedule, Info, WarningAmber, ErrorOutline, Check 계열을 동일한 선 두께의 VectorDrawable로 필요한 것만 추가한다. 실제 에셋 출처/라이선스는 도입 시 기록한다. 전체 extended icon 라이브러리 추가는 우선안이 아니다.
- 과제/영상 유형은 Assignment/PlayCircle + 텍스트. 체크 아이콘은 필터 선택·조회 피드백에만 사용하며 학습 완료를 뜻하지 않음.
- 글꼴은 시스템 Sans Serif로 시작. 네트워크 폰트 불필요. 한국어/영문/숫자·분반·긴 건물 이름 조합을 검증한다.
- 아이콘 컬러와 배지 텍스트는 테마 역할을 사용하고 비트맵에 색을 구워 넣지 않는다. Glance에서 사용할 아이콘은 RemoteViews에서 지원되는 리소스로 별도 확인한다.

## 7. 구현 시 예상 변경 파일

아래는 **다음 구현 단계의 예상 파일**이다. 경로 접두사는 `app/src/main/java/kr/ac/ssu/learningschedule/`이며, 실제 범위는 디자인 승인 후 확정한다.

| 파일/영역 | 예상 변경 |
|---|---|
| `app/theme/Theme.kt` | 공통 팔레트·타이포·shape 연결 |
| 신규 `core/ui/design/DesignPalette.kt`, `DesignDimensions.kt`, `DesignTypography.kt` | 앱/위젯이 역의존 없이 참조할 역할 토큰. 새 Gradle 모듈/도메인 모델을 만들지 않음 |
| 신규 `core/ui/components/StatusBanner.kt`, `SourceInfoBlock.kt`, `DeadlineBadge.kt`, `SectionHeader.kt` | 표현 전용 컴포넌트. feature 모델을 core에 역주입하지 않음 |
| `app/navigation/AppNavHost.kt`, `AuthenticatedNavHost.kt` | 기존 PrimaryNavigation 아이콘과 앱바 표현, 미리보기/실화면 공통 적용. 경로·Back·parent 로직 유지 |
| `app/home/presentation/HomeScreen.kt`, `HomeClasses.kt`, `HomeLearning.kt`, `RecentNotices.kt` | 섹션 위계·카드·메타데이터 |
| `feature/timetable/presentation/timetable/TimetableScreen.kt`, `WeeklyTimetableGrid.kt` | 색 블록·상태·폼·여백. `WeeklyTimetablePresentation.kt`의 배치 계산 변경은 초기 단계에 포함하지 않음 |
| `feature/timetable/presentation/detail/ClassDetailScreen.kt` | 핵심 수업 정보/원문 정보 구획 |
| `feature/learning/presentation/list/LiveLearningListScreen.kt` | 카드·필터·마감 표현. 필요 시 presentation 전용 `DeadlinePresentation.kt` 추가 |
| `feature/learning/presentation/detail/LearningDetailScreen.kt` | 마감 패널·상태·버튼 배치 |
| `feature/account/presentation/login/LoginScreen.kt`, `presentation/semester/SemesterSelectionContent.kt` | 폼·제목·오류·라디오 접근성 |
| `feature/notice/presentation/list/NoticeListScreen.kt`, `NoticeLinkCard.kt` | 목록 메타데이터·원문 이동·비활성 안내 |
| `app/settings/presentation/SettingsScreen.kt` | 그룹 제목·구획·저장 피드백 |
| `feature/widget/presentation/SsuScheduleWidget.kt`, 신규 `WidgetTheme.kt` | 공통 토큰을 Glance ColorProviders/TextStyle로 변환, 크기별 배치 |
| `feature/widget/presentation/WidgetUiStateMapper.kt` | 승인된 경우에만 시각 표시 포맷 연결. 후보/정렬/수량 선정은 변경하지 않음 |
| `app/src/main/res/drawable/ic_*.xml`, `res/values/strings.xml` | 아이콘·접근성 명칭·승인된 UI 문구 |
| 관련 `src/androidTest`·`src/test` | 의미 있는 탐색/상태/접근성 계약 검증, 기존 기능 assertion 유지 |

`Room`, DataStore 키·저장 시점, WorkManager 주기·정책, LMS Gateway, 인증/개인정보 정책, Domain/Repository/UseCase, 7개 모델에는 디자인 때문에 변경할 이유가 없다. Gradle 의존성 업그레이드도 하지 않는다. `ssu_schedule_widget_info.xml` 최소 크기 변경은 별도 승인 시에만 예상 범위에 추가한다.

## 8. 별도 제안으로 남기는 기능/정책 항목

| 제안 | 이유 | 이번 단계 결정 |
|---|---|---|
| S02 통합 새로고침 | 명세 EL-01과 현재 구현 차이. 여러 범위/부분 실패 조율 필요 | 기존 결손으로 기록. UI 정리 중 콜백을 임의 추가하지 않음 |
| S09 상태 안내 누르면 앱 열기 | 현재 일반 상태 렌더에 클릭 동작 없음 | 기존 ActionFactory·인증/학기 정책 안에서 추가할 별도 작업 |
| 위젯 최소 크기/요약 방식 변경 | 110×110의 정보량·가독성·터치 영역 상충 | 실제 크기별 시안 후 별도 승인 |
| 시간표 UTC 성공 시각의 KST 통일 | 수업 판단은 KST지만 화면 성공 시각은 UTC 문자열 | 표시 포맷 범위로 제안하되 관련 테스트와 원본 Instant 보존 확인 후 적용 |
| 마감 긴급도 24/72시간 배지 | 현재 없는 표현 등급 | 디자인 검토로 임계값 확정. 기존 정렬/7일 위젯 창은 유지 |
| 영속 과목 색상·새 정렬/완료 상태·수집 범위 확장 | 식별/저장/원본 계약의 기능 변화 | 이번 구현 계획에서 제외 |

## 9. 회귀 테스트 계획과 완료 기준

기존 기능 테스트를 새 UI에 맞춘다는 이유로 삭제하거나 assertion을 약화하지 않는다. 문구/클릭 영역이 바뀌면 기존 행동을 보장하는 의미 기반 selector로 보완하고, 변경 전후 같은 기능 시나리오가 통과해야 한다.

| 검증 축 | 주요 기존 테스트/시나리오 | 수용 기준 |
|---|---|---|
| 구조/보안 | `DomainLayerBoundaryTest`, `DomainModelInvariantsTest`, `AuthenticationSecurityTest`, `M53SourceValidationAndSecurityTest` | 5/17/7 경계·비밀번호 비저장·학교 데이터/공지 분리 유지 |
| 인증/학기/경합 | `AuthenticationUiTest`, `SemesterSelectionUiTest`, 기존 M5.2 stress suite | 로그인 취소/정리 실패, A→B→A, 지연 응답, 로그아웃 후 구 개인 데이터 비노출 |
| 홈/시간표 | `HomeClassesUiTest`, `TimetableUiTest`, `WeeklyTimetableUiTest`, `WeeklyTimetablePresentationTest`, `CurrentNextClassesTest` | 현재/다음 경계, 동시 수업, 15세션/주말/불완전 원본/짧은 수업/자정, 상세 선택과 갱신 무효화 유지 |
| 학습 | `LearningScreenTest`, `LearningNavigationUiTest`, `LearningDeadlineTime` 관련 기존 테스트 | 과목·유형 필터, 예정/지난/미확정, 캐시·부분 실패·조회 전환·상세 클릭 직전 검증 유지 |
| 공지 | `NoticeListUiTest`, `NoticeLinksHomeUiTest` | 분야/목록 실패 분리, 선호 미저장, 원문 직접 이동, 명시 마감 없을 때 비활성 유지 |
| 설정/위젯 | `WidgetSettingsDataStoreAndUiTest`, `SsuScheduleWidgetIntegrationTest`, `WidgetRefreshWorkManagerAndLogoutTest`, `WidgetDeepLinkNavigationTest` | 최소 1종, 168시간/수량, 공지 미표시, 원본 성공 시각, S04/S06/S05 목적지·콜드 스타트·범위 재검증 유지 |
| 탐색 | `AppNavigationTest`, `MainActivityBackTest` | 4탭/설정 진입, 상세의 parent 선택, 시스템 Back/외부 브라우저 복귀 유지 |
| 시각/접근성 | 합성 fixture, Light/Dark, 320/360/412dp, 글씨 1.0/1.3/1.5/2.0, TalkBack·Switch Access | 잘림·겹침·색상만의 상태 없음, 48dp 독립 터치, 긴 한글/영문/숫자·IME 접근, 의미 있는 읽기 순서 |

구현 후 기본 명령은 `:app:testDebugUnitTest`, `:app:assembleDebug`, `:app:assembleDebugAndroidTest`, `:app:lintDebug`, `:app:connectedDebugAndroidTest --max-workers=1 --console=plain`, `git diff --check`다. 운영 서버 opt-in 스모크와 합성 회귀는 구분한다. 기존 M5.1의 301 JVM / 107 계측 기록을 현재 전체 건수로 고정하지 않고 새 실행 XML의 실제 pass/fail/skip을 기록한다. 단순 색상 상수 복제 검증보다 마감 경계·접근성 읽기 순서·실제 레이아웃 회귀를 검증한다.

상태 fixture에는 미로그인, 학기 미선택, 최초 로딩, 정상 0건, 필터 0건, 전체 실패/캐시 없음, 실패/캐시 있음, 부분 실패, 정보 누락, 저장 실패, 만료/로그아웃을 포함한다. 위젯은 수업만/학습만/둘 다 및 충돌 1/2/3건 이상, 긴 제목, 원본 성공 시각 없음/있음, 설정 복구를 조합한다. 디자인 승인 후 핵심 화면과 최악 상태를 골라 스크린샷 기준선을 만든다.

## 10. 실기기 M5.4 인계

1. Pixel 계열과 Samsung One UI 등 실제 지원 런처에서 추가/삭제/리사이즈, 110×110·220×170·280×260 근처와 경계 크기 확인. 셀 크기·dp·OS/런처/앱 빌드 SHA를 함께 기록.
2. Light/Dark, 밝고 어두운 홈 배경, 글씨 1.0/1.3/1.5/2.0 및 디스플레이 확대를 교차 검증. 최소 크기에서 상태/시각/‘그 외’ 잘림과 터치 중첩을 우선 확인.
3. 앱 캐시 존재 시 첫 홈 및 위젯 선택 후 상세 표시 2초 목표 측정. 네트워크 응답과 앱 렌더를 분리하고 콜드/웜 시작을 구분. 반복 측정 원시값·기기·온도/절전 상태 기록.
4. 위젯 수업/학습/그 외 항목의 정확한 목적지, 로그인 필요/학기 변경/삭제된 캐시/계정 전환/콜드 스타트/시스템 Back 확인.
5. 로그아웃 직후 모든 위젯 인스턴스에서 개인 과목·제목·강의실이 사라지는지 **런처 화면으로 확인**. 저장소 삭제/콜백 성공만으로 통과시키지 않음.
6. 절전·백그라운드 제한·재부팅·시간 경과에서 WorkManager 로컬 재평가와 마지막 원본 성공 시각 보존 확인. 정시/실시간 갱신을 보장하는 표현 금지.
7. TalkBack으로 탭 선택·카드·스위치·라디오·오류/부분 실패를 읽고 키보드/스위치 탐색과 글씨 확대 시 접근성 초점 이동 확인.
8. M5.3의 남은 공식 u-SAINT/LMS 원본 대조, 영상 수집 범위, 외부 원문 실제 도착은 별도 검증으로 인계. 합성 화면의 시각 완성도로 학교 데이터 정확성 완료를 선언하지 않음.
9. 실계정 캡처는 학번·이름·과목/항목·URL·토큰을 저장소에 넣지 않음. 공유 기준선은 합성 데이터만 사용.

## 11. 기술 근거

공식 문서는 현재 API의 방향을 확인하는 근거다. 프로젝트에 고정된 버전에서 사용 가능 여부를 컴파일로 확인하고 새로운 M3 Expressive API/컴포넌트를 무조건 도입하지 않는다.

- M3의 ColorScheme·Typography·Shapes 역할을 공통 토큰의 접점으로 사용: [Material 3 in Compose](https://developer.android.com/develop/ui/compose/designsystems/material3).
- 기본 컴포넌트의 접근성 의미와 최소 터치 영역을 활용하되 실제 중첩/읽기 순서 확인: [Compose 접근성 기본값](https://developer.android.com/develop/ui/compose/accessibility/api-defaults).
- Glance는 별도 레이아웃/크기 모델을 사용하므로 앱 Compose 뷰를 직접 공유하지 않음: [Build UI with Glance](https://developer.android.com/develop/ui/compose/glance/build-ui).

## 12. 이번 실행 증거 및 미검증 범위

### 12.1 실행 환경 및 캡처

- Android SDK의 `Pixel_8_Pro` AVD를 `-no-window -read-only -no-snapshot -no-audio -port 5554`로 실행. 기존 연결 기기는 없었음. API 36, 1344×2992px, density 480dpi, 논리 폭 448dp, 시스템 font_scale 1.0. **320/360dp의 소형 화면 검증 결과가 아니다.**
- JDK는 Gradle에 이미 설치된 Temurin 17 사용, `ANDROID_HOME`은 현재 명령에만 설정. 다른 Worktree 파일·시스템 전역 설정은 변경하지 않음.
- 앱/계측 APK 빌드 성공. 임시 진단 테스트는 기존 `WeeklyTimetableUiTest`의 합성 인증·학기·15개 수업·Room fixture와 `LearningScreenTest`의 합성 목록 fixture를 재사용했다. production Compose를 렌더했으며 앱 main 소스는 수정하지 않았다.
- S02/S03/S04는 실제 `AuthenticatedNavHost`와 앱 테마를 거쳤다. 수업 판단용 Clock은 `2026-11-15T22:20:00Z`(KST 월요일 07:20)로 고정했고 원본 성공 시각은 실행 시각이다. 여러 동시 수업을 의도적으로 넣었다. S02의 학습·공지 하단 영역은 이 캡처에 포함되지 않는다.
- S05는 `LearningListContent` 단독 렌더로 앱바/하단 탭이 없다. 기존 fixture의 식별 정보 없는 항목 2건이라 상세 불가 안내가 보인다. `dueAt == fixture.now`인 예정 경계 예시이며 실제 11월 23일 운영 일정이 아니다. 이 한 장으로 정상 식별 항목·다른 마감 상태를 실행 검증했다고 판단하지 않는다.
- S01은 실제 MainActivity의 미로그인 Debug 화면을 adb로 캡처했다. 비어 있는 입력만 있고 운영 인증을 요청하지 않았다. ‘화면 이동 미리보기’는 Debug 전용 UI다.
- 임시 테스트 최초 실행에서 캡처 보조 코드의 한글 selector 인코딩 오류로 S02 캡처가 실패했다. 보조 코드를 UTF-8로 수정한 뒤 시간표 캡처 1건과 앞서 성공한 학습 캡처 1건을 확보했다. 제품 기능 실패로 집계하지 않는다. 임시 진단 테스트 파일은 캡처 후 제거했고, 재현 방법과 추가 메서드는 [캡처 기록](evidence/capture-recipe.md)에 보존했다.

| 화면 | 실행 증거 | 판정 범위 |
|---|---|---|
| S01 | [로그인](evidence/ui-design/S01-login-light.png) | 실제 미로그인 Debug 화면, Light/기본 글씨만 |
| S02 | [홈 상단](evidence/ui-design/S02-home-light.png) | 합성 복수 현재 수업·안내 위계·내용 폭 카드·하단 탭 확인 |
| S03 | [상단](evidence/ui-design/S03-timetable-top-light.png), [가로 이동 후](evidence/ui-design/S03-timetable-grid-light.png) | 합성 겹침 lane·단색 블록·스크롤 확인. 가로 이동 후에는 시간축/요일 헤더가 화면 밖으로 함께 이동함 |
| S04 | [수업 상세](evidence/ui-design/S04-class-detail-light.png) | 합성 원문·누락 시각·의도적 LMS 링크 비활성 확인 |
| S05 | [목록 내용](evidence/ui-design/S05-learning-content-light.png) | 단독 content, 합성 식별 불가 항목·기본 필터 확인 |
| S06/S07/S08/S09 | 이번 실행 캡처 없음 | **코드·설계 기반 진단**. 기존 테스트 기록과 이번 직접 관찰을 구분 |

![현행 화면 모음 — S01 실제 Debug 로그인, 나머지는 합성 화면](evidence/runtime-contact.png)

### 12.2 검증 결과 및 한계

- `:app:assembleDebug :app:assembleDebugAndroidTest`: 성공. 캡처 보조 코드 수정 후 `:app:assembleDebugAndroidTest` 재빌드 성공.
- 진단 캡처 테스트: 최종 시간표 1건 PASS, 학습 1건 PASS. 전체 기능 회귀·lint·운영 스모크는 이번 문서 단계에서 실행하지 않음.
- 빌드 중 기존 Kotlin 2.4.0/Gradle 8.13 관련 권장 버전 경고와 D8 Kotlin metadata 파싱 경고가 발생했지만 APK 생성/진단 실행은 성공했다. 디자인 단계에서 빌드 도구를 임의 갱신하지 않았고 다음 구현 단계의 빌드 기준선 확인 항목으로 남긴다.
- 제안 색상 대비 **60쌍 계산, 60쌍 목표 통과**. 실제 화면 대비·다크/큰 글씨·TalkBack/키보드·실기기/런처·2초 성능 수용 테스트는 미실행이다. S01 adb 기동 1회의 TotalTime은 2330ms였으나 캐시 홈/상세 목표와 다른 미로그인 Debug 기동이므로 성능 합격/불합격 근거로 사용하지 않는다.
- 개선안 도식은 SVG로 작성한 정보 위계 예시이며 실제 dp·터치 영역·글자 크기 수용을 입증하지 않는다. 코드/동작·픽셀 일치 비교 시안이 아니며 위젯 Small/Medium 구현 가능성을 주장하지 않는다.
- 최종 변경은 `docs/design/` 문서·이미지·재현 자료에 한정한다. 기존 tracked 파일 변경 없음, `git diff --check`와 문서 로컬 링크·이미지 형식 검사 수행. PR/커밋/병합은 진행하지 않았다.
