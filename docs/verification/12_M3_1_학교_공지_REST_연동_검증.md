# M3.1 학교 공지 REST 연동 검증

검증일: 2026-11-19 (KST). 대상: [Issue #25](https://github.com/ID4372/ssu-learning-schedule/issues/25), 상위 #5.
브랜치 `ID4372/m3-1-notice-rest-integration`, 시작 HEAD 및 `git fetch origin` 후 main 모두 `99d7ad73b95e6dd5c53d47b6d795440df1d684bf`.
기존 Worktree가 깨끗함을 확인하고 사용했다. 다른 Worktree의 변경을 가져오거나 수정하지 않았다.

## 1. 근거 및 실제 REST 계약

요구사항 공지-01~05, 모듈 구현 설계 03/11, 도메인 기준본, 코딩 표준, S07, Public Notices PoC README와 `.github/workflows/notices-rest-poc.yml`, 기존 검증 문서 01/02를 검토했다.
PoC 실행 코드는 인증 없이 `/api/notices/categories`, `/api/notices?page=1`을 요청한다. 과거 CI 성공을 현재 성공으로 간주하지 않고 아래 공개 요청을 새로 실행했다.

upstream 조사 리비전: [`ghdtjdwn/ssuMCP@2fed24b8b293499480070c8d689b03a04eedbdf7`](https://github.com/ghdtjdwn/ssuMCP/tree/2fed24b8b293499480070c8d689b03a04eedbdf7).
이는 조사한 공개 소스 버전이며 운영 배포 SHA와 동일하다는 보장은 없다.

- [NoticeController](https://github.com/ghdtjdwn/ssuMCP/blob/2fed24b8b293499480070c8d689b03a04eedbdf7/src/main/java/com/ssuai/domain/notice/controller/NoticeController.java): REST 경로 및 요청 인자.
- [Notice DTO](https://github.com/ghdtjdwn/ssuMCP/blob/2fed24b8b293499480070c8d689b03a04eedbdf7/src/main/java/com/ssuai/domain/notice/dto/Notice.java), [NoticeListResponse](https://github.com/ghdtjdwn/ssuMCP/blob/2fed24b8b293499480070c8d689b03a04eedbdf7/src/main/java/com/ssuai/domain/notice/dto/NoticeListResponse.java), [ApiResponse](https://github.com/ghdtjdwn/ssuMCP/blob/2fed24b8b293499480070c8d689b03a04eedbdf7/src/main/java/com/ssuai/global/response/ApiResponse.java): 실제 외부 필드와 봉투.
- [RealNoticeConnector](https://github.com/ghdtjdwn/ssuMCP/blob/2fed24b8b293499480070c8d689b03a04eedbdf7/src/main/java/com/ssuai/domain/notice/connector/RealNoticeConnector.java): SCATCH 출처, 분야, 게시일 처리, 페이지 수 계산 및 마감 필드 null 생성 근거.

| 항목 | 확인 결과 |
|---|---|
| 운영 기본 주소 | `https://ssumcp.duckdns.org` (공식 README와 공개 직접 요청 대조) |
| 앱 구현 경로 | `GET /api/notices?page=1[&category=...]`, `GET /api/notices/categories` |
| 인증 | 계정·API 키·토큰·쿠키 없이 HTTP 200 확인. 앱도 인증 인자를 받지 않음 |
| 지원 출처 | 이번 앱 어댑터는 `scatch.ssu.ac.kr` 학교 공지만 지원. 행의 `department`는 게시 부서/출처로 보존 |
| 분야 조회 | `data.categories`의 `{slug,label}`. 목록 요청은 `category=slug`, 행은 문자열 `category` |
| 확인된 분야 | 학사, 장학, 국제교류, 외국인유학생, 채용, 비교과·행사, 교원채용, 교직, 봉사, 기타 |
| 페이지 | `page`는 1부터 시작. `currentPage`, `totalPages` 반환. 클라이언트 크기·커서 인자는 없음. 표본 페이지당 15건이며 고정 크기로 가정하지 않음 |
| 공지 ID | REST 목록 DTO와 실제 응답에 별도 `id` 없음. 정확한 `link`를 기술적 식별 근거로 보존 |
| 필수 업무 값 | `title`, `date` (`YYYY-MM-DD`), `department`, `category`, `link` |
| 기타 실제 필드 | `status`, `author`, `sourceDepartment`, `publishedAt`, `deadlineAt`, `timezone`, `statusReason`, `deadlineConfidence`. 필요한 값만 매핑 |
| 명시적 마감 | `deadlineAt` 필드는 존재하나 실표본은 모두 null. 목록 커넥터도 null 생성. non-null 값의 공식 마감 의미·시간대·confidence 계약은 미검증 |
| 정상 봉투 | `{data:{items:[],currentPage:1,totalPages:1,empty:true,note:...},error:null,traceId:...}` |
| 오류 봉투 | HTTP 400 표본: `data:null`, `error:{code:"VALIDATION_FAILED",message:...}`, `traceId`. 원본 오류 메시지와 trace ID는 보관/노출하지 않음 |

Controller에는 `GET /api/notices/search?keyword=...`, `GET /api/notices/department?department=...`도 존재한다. 검색 경로는 정상 빈 응답 형태 검증에만 사용했고 앱에는 구현하지 않았다. 학과별 경로의 upstream에는 SSUFID 출처 매핑이 있지만 실제 운영 응답·호스트·분류를 검증하지 않았으므로 앱 지원 출처로 선언하지 않는다. MCP에 있는 상세/진행 공지 기능을 REST 경로로 임의 추가하지 않았다.

`totalPages`는 upstream이 HTML의 숫자 페이지 링크와 현재 페이지에서 계산한다. 학교 전체 이력의 마지막 페이지를 뜻하는지는 미검증이다. `NoticePage`는 서버 보고 값만 유지하고 `isSingleReportedPage`도 단지 보고된 단일 페이지라는 뜻이다. 특정 분야/출처/페이지를 전체 공지로 선언하거나 자동으로 모든 페이지를 수집하지 않는다. 현재 페이지 불일치, 1 미만 총 페이지, 현재 페이지가 총 페이지를 초과한 응답은 `INVALID_RESPONSE`다.

## 2. 통신 및 계층

| 위치/클래스 | 책임 |
|---|---|
| `core/integration/notice/NoticeClient.kt` | 제한된 공개 요청 타입, HTTP 응답 봉투, 별도 `PublicNoticeClient` |
| `feature/notice/data/remote/NoticeRemoteDataSource.kt` | HTTP/네트워크/JSON·오류 봉투 구분 |
| `feature/notice/data/mapper/NoticeMapper.kt` | 필수 값·날짜·원문 URL 검증, 분야 관계와 동일 공지 중복 처리 |
| `feature/notice/data/repository/NoticeRepositoryImpl.kt` | 캐시 없는 요청별 cold Flow, LOADING 이후 결과 제공 |
| `feature/notice/domain/repository/NoticeRepository.kt` | Repository 계약 및 순수 내부 조회 범위·페이지·식별자·진단 타입 |

외부 JSON 객체는 Data 내부에만 머문다. Domain/Presentation에 외부 DTO를 전달하지 않는다. 기존 `Notice`, `NoticeCategory` 및 나머지 5개 업무 모델은 변경하지 않았다. 식별자·상태·범위 타입은 업무 모델의 대체가 아닌 기술적 결과 봉투다.

별도 Ktor CIO 인스턴스에는 LMS 인증·쿠키·로깅 플러그인을 설치하지 않는다. `LmsGateway`를 참조하지 않고 학교 인증정보 인자를 받지 않는다. 호스트와 경로는 고정하고 분야는 UTF-8 쿼리 인코딩한다. 자동 리다이렉트 및 재시도를 끄며 인증 헤더·API 키를 만들지 않는다. JVM 기록 엔진으로 실제 요청 메서드/호스트/쿼리/인증 헤더 부재를 검사한다.

`app/build.gradle.kts`에 기존 LMS가 런타임 전이 의존성으로 사용하던 `ktor-client-cio:3.4.1`, `kotlinx-serialization-json:1.10.0`만 직접 의존성으로 명시했다. 별도 HTTP 라이브러리·자체 서버는 추가하지 않았다. M1.5와 텍스트 병합 충돌 가능성이 있는 공통 파일은 이 파일 하나다. 다른 Gradle 파일·앱 초기화·Navigation·Room·시간표·Subject·로그아웃·동기화 코드는 변경하지 않았다.

연결 8초, 소켓 읽기 25초, 요청 전체 30초를 앱 정책으로 설정했다. upstream 설정의 SCATCH 타임아웃 기본값은 8초이나 운영 설정 값은 미확인이다. 공개 공지 GET의 호출량 한도는 확인되지 않았고 부하를 주어 429를 유도하지 않았다. HTTP 429/503/504 등은 `SERVICE_ERROR`, `httpStatus`, `Retry-After`를 보존한다. 실제 일시 장애·한도 응답은 유도하지 않았으며 합성 응답으로 검사했다. 소켓/연결/DNS/TLS 등 IOException은 `NETWORK_ERROR`; 코루틴 취소는 오류 상태로 숨기지 않고 전파한다.

## 3. 매핑·불완전 원본·URL 정책

| 외부 값 | 내부 처리 |
|---|---|
| `title` | `Notice.title`; 문자열·비어 있지 않음 확인 |
| `date` | 엄격한 `LocalDate` 파싱 → `postedDate` |
| `department` | `Notice.source`, 식별자의 부서 출처. 비어 있으면 불완전 행 |
| `link` | 검증 후 원문 문자열 그대로 `originalUrl` 및 기술적 식별자에 보존 |
| `category` | 원본 문자열 그대로 `NoticeCategory` 집합. 누락 시 임의 '기타' 생성 금지 |
| `deadlineAt` | null/미제공 시 `dueAt=null`. non-null은 계약 재검증 필요 진단으로 해당 행을 제외하고 `INVALID_RESPONSE` |
| `categories[].slug/label` | 요청에 쓰는 slug와 표시용 `NoticeCategory(label)`을 분리해 보존 |

식별자는 `(scatch.ssu.ac.kr, department, 정확한 link)`다. 서버가 제공하지 않은 숫자 ID/UUID를 생성하지 않는다. 원문 URL은 서버 ID의 대체 값이라고 구분해서 사용하며 영구적인 안정성을 주장하지 않는다. 쿼리의 페이지 값·slug 등이 바뀌는 링크를 임의 canonicalize하지 않으므로 같은 공지가 다른 링크로 나오면 별개로 유지될 수 있다. Room 키 확정 시 재검증이 필요하다.

동일 식별자와 같은 업무 값에 다른 분야만 있으면 한 공지의 분야 집합으로 합친다. 정확히 같은 행은 중복 제거한다. 같은 식별자의 제목/날짜 등 충돌은 진단을 남기고 결과를 `INVALID_RESPONSE`로 반환한다. 출처나 URL이 다르면 제목이 같아도 합치지 않는다. 서버 행 순서를 보존하며 M3.3 정렬은 수행하지 않는다.

원문 URL 허용 조건은 절대 HTTP(S), 정확한 `scatch.ssu.ac.kr` 호스트(대소문자 무시), 기본 포트 또는 스킴에 맞는 80/443이다. 사용자정보(`user:pass@`), 다른 호스트/접미사 위장, 비표준 포트, 상대 경로, 백슬래시, 문법 오류를 차단한다. `javascript:`, `file:`, `intent:` 등도 차단한다. 실제 원본이 절대 URL이므로 상대 주소 해석·기본 주소 연결은 구현하지 않는다. 공백 제거·오타 수리·원문 URL 생성·학교 인증정보 추가를 하지 않는다. 원문 리다이렉트의 최종 목적지는 이번에 조회하지 않았고 외부 브라우저 실행과 해당 후속 정책은 M3.4 범위다.

목록 Flow는 `LOADING` → `SUCCESS / EMPTY / NETWORK_ERROR / SERVICE_ERROR / INVALID_RESPONSE`를 제공한다. HTTP 2xx·정상 봉투·정상 페이지·일관된 empty 플래그와 실제 0행일 때만 `EMPTY`다. 빈 JSON, 필수 봉투/필드 누락, 잘못된 날짜/URL/분야, 불일치 페이지를 정상 0건으로 숨기지 않는다. 일부 행이 불완전하면 검증된 행과 행 인덱스/문제 종류를 함께 반환하되 전체 상태는 `INVALID_RESPONSE`다. 이 부분 결과를 정상 스냅샷으로 저장하면 안 된다. 오류에는 공개 제목·원문 JSON·서버 메시지를 넣지 않는다.

각 요청의 Flow에는 원래 분야·출처·페이지 범위가 들어간다. 공유 mutable 상태나 영속 캐시가 없어 병렬/역순 완료가 다른 요청을 덮어쓰지 않는다. `SUCCESS`는 해당 페이지 응답의 유효성을 의미하며 전체 공지 확보를 뜻하지 않는다. 이전 결과를 디스크에 보존하거나 앱 재시작 후 복원했다는 기능은 없다.

## 4. 실제 공개 REST 검증

Windows 호스트에서 [명시 실행 스크립트](./m3_1_public_rest_smoke.py)를 실행했다. 외부 서버에 의존하는 스크립트이며 일반 JVM 테스트에 연결하지 않는다. 원본 제목/링크/JSON은 출력하지 않고 상태와 집계만 출력한다.

| 요청 | 실제 결과 |
|---|---|
| categories | HTTP 200, 10개 |
| page=1 | HTTP 200, 15건, currentPage=1, totalPages=10 |
| page=2 | HTTP 200, 15건, currentPage=2, totalPages=10 |
| category=학사&page=1 | HTTP 200, 15건, currentPage=1, totalPages=10 |
| page=0 | HTTP 400, VALIDATION_FAILED 오류 봉투 |
| 일치하지 않는 검색어의 search | HTTP 200, 0건, empty=true, currentPage=1, totalPages=1 |

목록 표본의 원문 호스트는 모두 SCATCH이며 non-null 마감은 0건이었다. 검색의 정상 0건은 동일 `NoticeListResponse` 계약의 빈 결과 검증이다. 일반 목록 경로에서 모든 분야의 마지막 페이지·빈 페이지를 실측한 것은 아니다. 장기 가용성·공지 전체 정확성·학과별 지원·non-null 마감은 미검증이다. web 도구에서는 운영 URL을 열지 못했지만 로컬 직접 HTTPS 요청은 위와 같이 성공했다.

Android에서는 별도 `PublicNoticeSmokeTest`를 추가했다. 기본 기기 회귀 실행은 건너뛰며 `noticeLiveSmoke=true`를 명시한 경우에만 실제 `PublicNoticeClient` → Repository 경로로 분야와 첫 페이지를 확인한다. **API 36 Pixel_8_Pro 에뮬레이터에서 이 실제 REST 테스트 1개가 통과했다.** 분야는 SUCCESS/비어 있지 않음, 목록은 SUCCESS 또는 정상 EMPTY, currentPage=1, 마감 null을 검사했다. 제목·링크를 테스트 로그에 출력하지 않는다.

재현 명령 (JDK 17/Android SDK 경로는 각 환경에 지정):

```powershell
python docs/verification/m3_1_public_rest_smoke.py
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug
.\gradlew.bat :app:connectedDebugAndroidTest
.\gradlew.bat :app:connectedDebugAndroidTest '-Pandroid.testInstrumentationRunnerArguments.class=kr.ac.ssu.learningschedule.feature.notice.PublicNoticeSmokeTest' '-Pandroid.testInstrumentationRunnerArguments.noticeLiveSmoke=true'
```

## 5. 자동 검증 결과

최종 실행 결과는 아래 표에 기록한다. 초기 JDK 17 자동 탐색 실패는 Worktree의 Git 제외 `.local`에 Temurin 17.0.21+9를 준비하고 해당 프로세스의 `JAVA_HOME`만 지정하여 해소했다. Gradle/SDK 공통 설정 파일을 바꾸지 않았다. SDK 36, Gradle 8.13, 기존 AGP 8.11.1/Kotlin 2.4.0 구성이다.

| 검사 | 결과 |
|---|---|
| `:app:testDebugUnitTest` | 성공. 전체 106개(기존 86 + 신규 20), 실패/오류/skip 0 |
| `:app:assembleDebug` | 성공. `app/build/outputs/apk/debug/app-debug.apk` |
| `:app:assembleDebugAndroidTest` | 성공. `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` |
| `:app:lintDebug` | 성공. 오류 0, 경고 26 |
| `:app:connectedDebugAndroidTest` | 성공, 2분 51초. XML 기준 19개 중 18개 통과, 외부 REST opt-in 1개 의도적 skip, 실패/오류 0 |
| 명시적 Android REST smoke | 실제 운영 서버 요청 1개 테스트 통과, skip/실패/오류 0. 최종 4개 JVM/빌드/Lint 작업과 함께 실행해 `BUILD SUCCESSFUL in 1m 5s` |
| `git diff --check` 및 신규 파일 공백 검사 | 통과. 미추적 신규 파일 10개도 별도 검사, 후행 공백 없음 |

기기 회귀의 XML 집계를 기준으로 했다(Gradle의 진행 요약은 skip을 포함해 `Finished 20 tests`로 표시). 실제 학교 계정 로그인이나 실개인 학사 데이터 재검증은 하지 않았다. Android 24 등 다른 OS/실기기, Release 빌드는 미검증이다.

초기 테스트 작성 중 기록 엔진 capability/요청 context 및 Compose 생성 정적 필드 검사 오류를 수정했다. 최종 테스트는 모두 통과했다. 기존 Gradle 버전 경고, D8의 Kotlin 2.4 metadata 처리 경고가 남지만 APK 생성 및 API 36 실행은 성공했다. 이 작업에서 AGP/Kotlin/R8 공통 버전 업그레이드를 수행하지 않았다. Lint 경고에는 버전 갱신/TOML 권고 외에 기존 BouncyCastle 의존 JAR의 `TrustAllX509TrustManager`, 기존 Manifest의 `DataExtractionRules`가 포함된다. 공지 클라이언트에 신뢰 검사를 해제하는 코드는 추가하지 않았다.

Fake JVM 테스트는 정상 목록/0건, 연결 실패/타임아웃, HTTP 오류/Retry-After, 오류 봉투/JSON 손상, 필수 값 누락과 부분 원본, 출처/URL 식별 보존, 복수 분야/중복/충돌, URL 차단, 마감 null·게시일/제목 비추정, 분야/페이지 보존·불일치, 역순 병렬 요청·취소, 분야 목록, 학교 인증 헤더 부재를 검사한다. 이 테스트의 통과를 실제 서버 성공으로 대신하지 않는다.

## 6. 후속 인계 및 변경 경계

- M3.2: 이번 `NoticeRepository` 계약을 확장할 때 출처/분야/페이지와 식별자를 캐시 키에 포함한다. `INVALID_RESPONSE`의 일부 행으로 정상 캐시를 교체하지 않는다. 공유 캐시를 추가하면 같은 범위의 역순 응답 저장도 요청 세대로 조정해야 한다. URL 기반 식별자의 안정성, 분야 이름/slug 대응, upstream 총 페이지 정확성을 다시 확인한다. 영속 캐시·마지막 성공 시각·실패 시 보존은 아직 구현하지 않았다.
- S07: 상태별 로딩/정상 빈 결과/실패/불완전 원본 안내, 출처 및 현재 페이지 범위를 표시한다. Repository와 클라이언트 생성·수명 종료 연결은 후속 앱 조립 단계에서 수행한다. 이번에는 화면/Navigation/홈/Glance를 연결하지 않는다.
- M3.3: 현재 범위에서 분야 필터/게시일 정렬을 구현한다. 공식 non-null 마감 계약이 확보되기 전 마감 정렬 완료를 주장하지 않는다.
- M3.4: 검증된 `originalUrl`의 외부 브라우저 이동과 실행 실패 처리를 추가한다.
- M1.5: `app/build.gradle.kts` 의존성 블록만 충돌 가능. `core/database/`, 시간표 Repository/Entity, Subject 저장, 로그아웃, 동기화, 앱 초기화에는 변경 없음.

변경은 공지 Integration/Data/Domain 5개 Kotlin 파일, JVM 테스트 2개, opt-in Android 테스트 1개, 위 Gradle 파일, 본 문서와 공개 검증 스크립트다. Commit·Push·PR 생성·main 병합·Issue 수정은 하지 않는다. 개인 학사정보·인증 비밀은 사용하거나 문서에 기록하지 않았다.

최종 Git 상태: 위 전용 브랜치/HEAD 유지, `app/build.gradle.kts` 수정 1개 및 신규 미추적 파일 10개(총 11개). 스테이징 변경 없음. `.local` JDK/집계 로그와 APK/테스트 보고서는 Git 제외 상태다.
