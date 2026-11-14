# 숭실대학교 학습 일정 앱 — User Flow 개발 기준본

> 원본: `2. Userflow.html` · 수정 기준: `docs/requirements/requirements.md`와 `docs/ux/ia/IA_정보구조.md`  
> 확정: 2026-11-13 · 기존 로그인/탐색/예외 처리 흐름을 유지하고 공지·위젯 동작을 현재 요구사항에 맞게 조정함  
> 인터랙티브 확대·이동 버전: [UserFlow_개발_기준본.html](./UserFlow_개발_기준본.html)

## 전체 사용자 흐름

```mermaid
flowchart TB
subgraph START[앱 진입 · 인증 · 초기 조회]
 A([앱 실행]) --> DEST[진입 목적 기억 · 기본은 홈]
 DEST --> AUTH{인증 유효?}
 AUTH -->|아니오| LOGIN[학교 계정 입력 · 로그인]
 LOGIN --> OK{로그인 성공?}
 OK -->|아니오| FAIL[로그인 오류 안내] -. 재입력 .-> LOGIN
 OK -->|예| TERM
 AUTH -->|예| TERM{선택한 조회 학기 있음?}
 TERM -->|아니오| CHOOSE[조회 학기 목록 · 선택]
 TERM -->|예| LOAD[선택 학기 데이터 조회]
 CHOOSE --> LOAD
 LOAD --> RESULT{조회 결과}
 RESULT -->|성공| SAVE[조회 범위별 캐시와 마지막 성공 시각 저장]
 RESULT -->|정상 0건| ZERO[정상 빈 목록 · 오류 아님]
 RESULT -->|일시적 · 부분 실패| CACHE{해당 범위에 이전 데이터 있음?}
 CACHE -->|예| OLD[해당 범위 기존 값 · 시각 유지 / 실패 안내]
 CACHE -->|아니오| EMPTY[조회 실패 · 재시도 안내]
 EMPTY -. 재시도 .-> LOAD
 RESULT -->|인증 만료| LOGIN
 SAVE --> ROUTE{진입 목적}
 ZERO --> ROUTE
 OLD --> ROUTE
 EMPTY --> ROUTE
end

ROUTE -->|일반 실행| HOME
ROUTE -->|위젯 수업 항목| TD
ROUTE -->|위젯 학습 항목| DETAIL
ROUTE -->|위젯 안내| HOME

subgraph NAV[앱 홈 · 공통 탐색]
 HOME[홈 · 현재·다음 수업 / 임박 학습 일정 / 최근 학교 공지]
 MENU[하단 메뉴 선택]
 HOME --> MENU
 MENU -->|홈| HOME
 HOME -->|새로고침| REFRESH[학교 정보 재조회]
 REFRESH --> RF{갱신 결과}
 RF -->|성공 · 정상 0건| UPDATED[해당 범위 캐시·성공 시각 갱신 / 위젯 갱신 요청]
 UPDATED -.-> HOME
 RF -->|일시적 · 부분 실패| KEEP[해당 범위 기존 값 유지 · 실패 안내]
 KEEP -.-> HOME
end

subgraph TIME[시간표]
 TT[선택 학기 주간 시간표] -->|반복 수업 선택| TD[수업 상세 · 과목명 / 요일 / 시간 / 강의실]
 TD -. 뒤로 .-> TT
 TD -->|LMS 바로가기| TL{강좌 주소 있음?}
 TL -->|없음| TN[연결 불가 안내]
 TN -.-> TD
end

MENU -->|시간표| TT
HOME -->|수업 요약 선택| TD

subgraph LEARN[학습 일정]
 LIST[과제 · 동영상 강의 목록]
 LIST -->|선택 사항| FILTER[과목 · 유형 필터 / 마감순 정렬]
 FILTER --> LIST
 LIST -->|항목 선택| DETAIL[학습 상세 · 과목 / 제목 / 유형 / 마감일시]
 DETAIL -. 뒤로 .-> LIST
 DETAIL -->|LMS 바로가기| LL{항목 주소 있음?}
 LL -->|없음| LN[연결 불가 안내]
 LN -.-> DETAIL
end

MENU -->|학습 일정| LIST
HOME -->|마감 일정 선택| DETAIL

subgraph NOTICE[학교 공지]
 NL[공지 목록] -->|선택 사항| NF[조회 중 공지 분야 필터 / 최신순 · 명시적 마감일순]
 NF --> NR{필터 결과 있음?}
 NR -->|예| NL
 NR -->|아니오| NE[해당 공지 없음]
 NE -. 필터 변경 .-> NF
 NL -->|공지 선택| WEB[학교 공지 원문 · 외부]
 WEB -. 앱 복귀 .-> NL
end

MENU -->|학교 공지| NL
HOME -->|최근 학교 공지 선택| WEB

subgraph SETTINGS[설정]
 SET[설정 화면]
 SET --> ST[조회 학기 변경]
 ST --> STSAVE[새 학기 선택을 DataStore에 저장]
 STSAVE --> STSAVED{저장 성공?}
 STSAVED -->|아니오| STFAIL[기존 적용 학기 유지 · 저장 실패 안내]
 STFAIL -. 다시 선택 .-> ST
 STSAVED -->|예| APPLY[새 학기 즉시 적용 · 구 요청 무효화 / 화면·위젯 범위 전환]
 APPLY --> NEWCACHE{새 학기 캐시 있음?}
 NEWCACHE -->|예| NEWSHOW[새 학기의 기존 캐시 · 성공 시각 먼저 표시]
 NEWCACHE -->|아니오| NEWNONE[새 학기 자료 미조회 안내]
 NEWSHOW --> SYNC[새 학기 시간표 · 학습 일정 원본 재조회]
 NEWNONE --> SYNC
 SYNC --> SR{조회 결과}
 SR -->|성공 · 정상 0건| SYNCED[새 학기 범위 캐시 · 성공 시각 갱신]
 SR -->|실패| SE[새 학기 선택 유지 · 해당 캐시 보존 / 실패 안내]
 SE -. 재시도 .-> SYNC
 SYNCED -.-> SET
 SET --> WS[위젯 표시 종류 선택 · 수업 / 학습 일정]
 WS --> WV{한 종류 이상 선택?}
 WV -->|아니오| WERR[최소 한 종류 선택 안내]
 WERR -. 다시 선택 .-> WS
 WV -->|예| WSET[설정 저장 · 위젯 반영]
 WSET -.-> SET
 SET --> OUT[로그아웃]
 OUT --> CLEAR[인증 정보 · 개인 캐시 삭제 / 위젯 개인 정보 제거]
 CLEAR --> LOGIN
end

HOME -->|상단 설정| SET

subgraph WIDGET[스마트폰 홈 화면 일정 요약 위젯]
 ADD([위젯 추가]) --> READY{인증 · 캐시 상태}
 READY -->|미인증 / 자료 없음| GUIDE[로그인 · 조회 안내]
 READY -->|정상 캐시| CONTENT{선택 종류의 표시 항목 있음?}
 CONTENT -->|예| WSUM[현재·다음 수업 / 마감 임박 학습 일정 요약 · 마지막 성공 시각]
 CONTENT -->|아니오| WNONE[표시할 항목 없음 · 갱신 시각]
 READY -->|갱신 실패 · 이전 캐시 있음| WSTALE[이전 요약 · 마지막 성공 시각 / 갱신 실패 안내]
 WSUM -->|수업 항목 터치| WC[수업 상세 진입 목적]
 WSUM -->|학습 항목 터치| WL[학습 항목 상세 진입 목적]
 WSTALE -->|수업 항목 터치| WC
 WSTALE -->|학습 항목 터치| WL
 GUIDE -->|터치| OPEN[앱 로그인·조회 안내로 진입]
 WNONE -->|터치| OPEN
 WC --> DEST
 WL --> DEST
 OPEN --> DEST
end

SAVE -. 조회 성공 .-> READY
UPDATED -. 조회 성공 .-> READY
OLD -. 조회 실패 상태 변경 .-> READY
EMPTY -. 조회 실패 상태 변경 .-> READY
KEEP -. 조회 실패 상태 변경 .-> READY
SE -. 조회 실패 상태 변경 .-> READY
APPLY -. 학기 전환 즉시 적용 · 위젯 갱신 .-> READY
WSET -. 표시 종류 변경 .-> READY
CLEAR -. 개인 정보 삭제 .-> GUIDE
TICK[시간 경과 · OS 예약 작업] -. 저장된 캐시만 재평가 .-> READY

subgraph EXT[외부 LMS 이용]
 PAGE[선택한 LMS 강좌 · 항목 페이지]
 PAGE --> LA{LMS 로그인 필요?}
 LA -->|예| ELOGIN[LMS에서 별도 로그인]
 ELOGIN --> USE[강좌 확인 / 과제 제출 / 동영상 시청]
 LA -->|아니오| USE
end

TL -->|있음| PAGE
LL -->|있음| PAGE
RF -->|인증 만료| REAUTH[현재 화면 기억 · 재로그인]
REAUTH --> BACK[로그인 성공 후 목적 화면 복귀 · 재조회]
BACK --> LOAD
TD -. 하단 탐색 .-> MENU
LIST -. 하단 탐색 .-> MENU
NL -. 하단 탐색 .-> MENU
SET -. 닫기 .-> HOME

classDef decision fill:#fff3d6,stroke:#a67b2d,color:#463710;
classDef external fill:#e4f4ec,stroke:#3f8362,color:#174b34;
classDef error fill:#fdeceb,stroke:#b36565,color:#753b3b;
class AUTH,OK,TERM,RESULT,CACHE,ROUTE,RF,TL,LL,NR,SR,WV,READY,CONTENT,LA decision;
class WEB,PAGE,ELOGIN,USE external;
class FAIL,OLD,EMPTY,KEEP,TN,LN,NE,SE,WERR,GUIDE,WSTALE error;

```

## 확정 변경 사항

1. **공지 선택:** 홈의 ‘관심 공지 요약’을 ‘최근 학교 공지’로 변경하고, 공지 분야는 목록 조회 시 임시 필터로만 사용한다. 사용자 선호 정보는 저장하지 않는다.
2. **위젯 표시:** 요일별 시간표 격자 대신 앱이 저장한 최신 데이터로 현재·다음 수업 및 마감 임박 학습 일정의 요약을 표시한다. 위젯 설정에서는 수업·학습 일정 가운데 최소 한 종류를 선택한다.
3. **위젯 항목 터치:** 수업 항목은 수업 상세로, 학습 항목은 학습 항목 상세로 이동한다. 로그인 전·항목 없음·갱신 실패를 구분한다.
4. **캐시 및 인증:** 정상 0건과 실패를 구분하고 범위별 기존 데이터와 마지막 성공 시각을 보존한다. 인증 만료 시 재로그인을 안내하며 로그아웃 시 인증 정보·개인 캐시·위젯 정보 삭제를 요구한다.
5. **반복 수업 일정:** `Semester`에 속한 `Subject`의 `ClassSession`은 매주 반복되는 요일·시각·강의실이며, 날짜별 수업 회차를 생성하는 개념이 아니다. 현재·다음 수업은 한국 표준시 기준으로 판단한다.
6. **학기 변경:** DataStore에 선택 학기 저장이 성공하면 원본 재조회 전이라도 즉시 적용하며, 새 학기 캐시를 먼저 보여준다. 재조회 실패로 이전 학기에 돌아가지 않고 저장 자체가 실패한 경우에만 적용 전 상태를 유지한다.
7. **위젯 상태 갱신:** 원본 동기화 성공 외에도 범위별 조회 실패 상태가 변경되면 위젯을 갱신해 마지막 정상 조회와 실패 안내를 반영한다.

## 구현 시 검증 대상

- 동영상 강의의 표시 마감일시가 실제 출석 인정 종료 시각과 일치하는지 확인한다.
- 학기 전환 중 늦게 도착한 이전 학기 응답이 새 학기 데이터에 반영되지 않도록 한다.
- 위젯은 캐시를 재평가하며 Android의 백그라운드 작업 지연으로 정확한 실시간 갱신을 보장하지 않는다.
- 공지 연동을 위한 ssuMCP의 Android 접근 가능 운영 REST 주소와 응답 구조는 실제 테스트가 필요하다.

이 문서는 앱 화면 전환 및 사용자 행동의 기준이다. AI가 새로운 기능, 새 설정 화면 또는 관심 공지 선호 저장 기능을 임의로 추가해서는 안 된다.
