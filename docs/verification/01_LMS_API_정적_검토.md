# LMS-API 사전 검증 01 — 공개 소스 정적 검토

> **상태:** 공개 소스 정적 검토 완료 / **Android 연동·실계정·실기기 실행 검증 전**  
> **검토일:** 2026-11-14  
> **대상:** [chlwhdtn03/LMS-API](https://github.com/chlwhdtn03/LMS-API) `main` 의 README·Gradle·Kotlin 모델·공개 API  
> **우리 프로젝트 기준:** [요구사항](../requirements/requirements.md), [17개 모듈 설계와 통합 정책](../implementation/모듈별_구현_설계.md), [코딩 표준](../implementation/코딩_표준.md)

## 1. 검증 상태와 결론

| 구분 | 현재 확인 | 확인 수준 |
|---|---|---|
| 플랫폼 | Kotlin Multiplatform으로 Android 지원 명시 | **소스/README 확인** |
| 배포 의존성 | README 및 Gradle에 `io.github.chlwhdtn03:lms:1.6.13` | **선언 확인**, 다운로드·앱 빌드 미실행 |
| 라이브러리 자체 설정 | AGP 8.13.0, Kotlin 2.4.0, Android `minSdk=24` (`gradle/libs.versions.toml`) | **라이브러리 소스 설정만 확인**; 앱과 호환 여부 미검증 |
| 로그인 | `LmsApi.loginLMS(id, password, completion)` | **공개 시그니처 확인**, 실계정 미실행 |
| 학기 | `LmsApi.getTerms(completion)`, `Term` | **공개 시그니처·필드 확인**, 실제 학기값 미검증 |
| 시간표 | `LmsApi.getTimetable(year, semester)` / callback, U-Saint `TimetableCell` | **공개 시그니처·필드 확인**, 실제 조회 미실행 |
| 학습 목록 | `LmsApi.getTodoList(term, ...)`, `Subject.todoList` | **공개 시그니처·필드 확인**, 실제 조회 미실행 |
| 과목 매핑 | LMS `Subject.id` 존재, 시간표 `TimetableCell`에 대응 ID 없음 | **구조적 격차 확인**, 정확한 매핑 규칙 미확정 |
| 계정·학기 전환 | `LmsApi` 싱글톤이 세션/쿠키/토큰 공유 | **소스 확인**, 취소·경합 실험 전 |
| 정책·이용 허용 | 공식 API/인증 정보·자동화 접근 허용 여부 | **별도 확인 필요** |

> **주의:** 이 문서는 라이브러리의 소스가 설명하는 API 표면과 모델을 확인한 결과다. 학교 서버의 현재 성공률, Android 앱에서의 실제 호환성, 요청에 대한 사용 허가를 입증하지 않는다.

## 2. 실제 확인된 API와 모델

### 2.1 인증·학기·수업·할 일

- `LmsApi.loginLMS(id: String, password: String, completion: (LmsLoginResult) -> Unit)`로 로그인.
- `LmsApi.logout(completion: () -> Unit)`, `LmsApi.getTerms(completion: (LmsTermsResult) -> Unit)` 제공.
- `LmsApi.getTimetable(year: String?, semester: Semester?)`는 `suspend` 함수와 callback 버전 제공. `year`/`semester`를 생략하면 기본 기간이 사용되므로 **명시적 선택 학기 매핑 확인** 필요.
- `LmsApi.getTodoList(term: Term, loadingState: (Float) -> Unit = {}, completion: (LmsSubjectsResult) -> Unit)`로 과목·할 일 목록 조회. `getSubjects`는 공지·출석·점수 등 더 광범위한 내용을 조회하므로 무거운 경로라고 문서화되어 있음.
- `getTodoList`의 기본 오버로드는 분석 식별자를 사용하지 않는다. **`postHogDistinctId`는 전달하지 않는 것을 기본으로 하며, 별도 합의 없는 분석 기능은 활성화하지 않는다.**
- 라이브러리는 비동기 결과 콜백이 메인(UI) 스레드에서 실행된다고 보장하지 않으므로 Compose 상태 반영 시 명시적인 스레드 전환이 필요.

### 2.2 학기와 과목

- LMS `Term`: `id: Int?`, `name: String?`, `start_at: Instant?`, `end_at: Instant?`. ID·이름 누락이나 날짜 역전 등 원본 품질 확인 필요.
- LMS `Subject`: `id: Int`, `termId: Int`, `termName: String`, `name: String`, `professor: String`, `todoList: List<TodoList>`, `permissionFailed: Boolean` 등.
- **`Subject.id`는 LMS의 과목 ID**이며, 사용자·학기 범위가 결합된 Room 기술적 식별자로 활용할 후보. 실제 안정성/유일성은 원본 표본과 재조회로 확인해야 함.
- **`permissionFailed`는 과목 일부에서 정보 조회 실패가 가능한 모델임을 시사**하므로, 응답 전체 성공만으로 모든 과목 자료가 완전하다고 가정하지 않는다.

### 2.3 U-Saint 시간표와 LMS 과목 ID 사이의 공백 (핵심)

- U-Saint `Timetable.items: List<TimetableCell>` 각 셀은 `dayOfWeek`, `period`, `periodTime`, `subject`(과목명 문자열), `professor`, `time`(시간 문자열), `classroom` 필드를 제공.
- **공개 `TimetableCell` 모델에는 LMS `Subject.id`에 대응하는 과목 ID나 분반의 확정 기술 식별자가 없다.**
- 따라서 `TimetableCell.subject` 문자열만으로 LMS 과목을 확정 매핑하거나, 과목명이 같으면 무조건 하나의 `SubjectEntity`로 병합하는 것은 금지한다.
- 분반 표기·교수·시간·학기가 일치하는지 실제 자료를 대조해야 함. **검증 전에는 확실하지 않은 연관을 만들지 않는 원칙**을 유지한다.
- `TimetableCell`이 교시 단위로 중복될 수 있는지, `time` 문자열이 실제 강의의 시작/끝을 안정적으로 나타내는지 검증한다. `ClassSession`은 날짜별 수업이 아니라 반복 시간대다.
- **도메인 모델(7개 클래스)을 임의 변경하지 않는다.** 기술적 Room 식별자와 매핑 전략을 결정하기 전에 실제 응답을 확인한다.

### 2.4 학습 항목의 후보 식별자·마감·URL

- `TodoList`에는 `section_id`, `unit_id`, `component_id`, `assignment_id`, `moduleItemId` 등의 선택적 ID가 있다.
- `component_type`(예: `commons` 영상 / `assignment` 과제 / `quiz` 퀴즈), `title`, `url`을 제공.
- 시각 후보가 `due_date`, `due_at`, `submission_deadline`, `lock_at`, `late_at` 등으로 다양하다. **원본 필드 의미를 구분하지 않은 채 한 필드를 실제 마감일로 확정해서는 안 된다.**
- 여러 ID가 `null` 또는 센티널(`-1`, `0`)일 수 있으므로, 항목의 안정적 기술 키 조합·다시 조회했을 때 변하지 않는지·중복 여부 검증이 선행되어야 한다.
- `TodoList.url`이 비었거나 잘못된 경우를 허용하고, 과목 LMS 강좌 URL은 별도 확인한다. 확정 도메인의 선택적 URL을 강제로 만들어 넣지 않는다.
- `quiz` 등 요구사항 외 유형은 임의로 새 도메인 유형을 추가하지 않고, 요구사항대로 과제·영상 강의만 포함한다.

## 3. 아키텍처에 미치는 영향

**구조 변경은 아직 필요 없음:** 5개 서브시스템·17개 기능 모듈·7개 도메인 클래스 및 단일 Android `:app` 구조를 유지한다.

1. 03 학교 데이터 연동 어댑터가 외부 LMS/U-Saint 데이터 모델과 내부 모델을 분리한다.
2. 04 동기화 관리 및 공통 저장 조정자가 `SubjectEntity`의 사용자·학기별 연결·저장·삭제·FK 안전성을 책임진다.
3. 요청 시작 시 인증·학기·범위·세대·순번을 기록하고 **응답 저장 전 검증 + 로그아웃과 쓰기 직렬화**를 적용한다.
4. LMS API 자체도 **프로세스 내 단일 사용자 세션**을 공유하므로, 외부 호출 시작/취소/로그아웃과의 경합까지 검증한다. 라이브러리 내부 `sessionMutex` 존재가 앱 수준의 모든 동시성 문제 해결을 보장하지는 않는다.
5. 정상 0건과 부분 실패, 실패 시 캐시 보존·원본 성공 시각 분리는 기존 확정 정책을 지킨다.

## 4. 실계정/실기기 PoC 필수 확인 목록

- [ ] 허용된 테스트 계정/접근 정책과 개인정보 처리 방침 확인. **아이디·비밀번호·토큰·쿠키·원본 개인 정보 출력/커밋 금지**.
- [ ] 실제 Android 환경에서 Gradle `1.6.13` 의존성 해결과 컴파일/기동 확인; Kotlin·AGP/Android 플러그인 충돌 및 APK 최소 버전 확인.
- [ ] `loginLMS` 성공/실패/인증 만료/로그아웃/재로그인의 실제 동작 확인.
- [ ] `getTerms`: 학기 ID·학년도·학기 표시의 정확성과 선택 학기 매핑 확인.
- [ ] `getTimetable(year, semester)`: 과목명·분반·요일·시각·교시·강의실 원본과 대조.
- [ ] `getTodoList(term)`: `Subject.id`·`termId`, 과제·영상 `component_type`, 각 ID 및 원문 `url` 확인.
- [ ] 동일 학기에서 U-Saint 시간표와 LMS 과목을 연결할 **신뢰 가능한 근거**가 있는지, 같은 이름/다른 분반/교수명 편차 사례 검증.
- [ ] `due_date`, `due_at`, `submission_deadline`, `lock_at`, `late_at`이 실제 학교 화면의 마감과 어떻게 대응하는지 확인. 날짜 단독 입력/시간대/누락 대비.
- [ ] 하나의 과목에서 `permissionFailed`가 true인 경우 등 전체 성공과 부분 실패 구분 확인.
- [ ] A로그인→요청→로그아웃→B로그인, 학기 A→B→A, 응답 도착 순서 역전에서 개인정보/캐시 격리 확인.
- [ ] 네트워크 실패·정상 0건·API 응답 오류를 안전하게 표현하며 원본 데이터를 임의 생성하지 않는지 확인.
- [ ] 상세 링크 사용 시 외부 브라우저 별도 로그인 필요 여부와 지원 스킴/URL 구조 확인.

**검증 산출물:** 원본 개인정보를 제거한 필드 유무·형식·원본과의 일치 여부, 테스트 시각/버전·기기·성공/실패 표, 매핑 가능/불가능 사례. 필요 시 민감 정보는 리포지토리에 올리지 않고 테스트 기기에만 보관한다.

## 5. 출처 (2026-11-14 확인)

- [LMS-API README · 설치·API 시그니처·주의사항](https://github.com/chlwhdtn03/LMS-API/blob/main/README.md)
- [라이브러리 Gradle 의존성 설정](https://github.com/chlwhdtn03/LMS-API/blob/main/library/build.gradle.kts) 및 [버전 카탈로그](https://github.com/chlwhdtn03/LMS-API/blob/main/gradle/libs.versions.toml)
- [LmsApi 싱글톤·세션 관리](https://github.com/chlwhdtn03/LMS-API/blob/main/library/src/commonMain/kotlin/io/github/chlwhdtn03/LmsApi.kt)
- [Term](https://github.com/chlwhdtn03/LMS-API/blob/main/library/src/commonMain/kotlin/io/github/chlwhdtn03/data/Lms/Term.kt) / [Subject](https://github.com/chlwhdtn03/LMS-API/blob/main/library/src/commonMain/kotlin/io/github/chlwhdtn03/data/Lms/Subject.kt) / [TimetableCell](https://github.com/chlwhdtn03/LMS-API/blob/main/library/src/commonMain/kotlin/io/github/chlwhdtn03/data/Lms/Timetable.kt) / [TodoList](https://github.com/chlwhdtn03/LMS-API/blob/main/library/src/commonMain/kotlin/io/github/chlwhdtn03/data/Lms/TodoList.kt)

> **마지막 확인:** 공개 저장소의 `main`은 변경될 수 있으므로 실제 Android PoC를 수행할 때 의존성 버전과 확인한 소스 리비전을 고정한다.
