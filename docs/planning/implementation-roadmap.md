# SSU Learning Schedule — Android 개발 실행 로드맵

> 생성: 2026-11-16 · 현황 갱신: 2026-11-28 · 상태: 0.1.11 구현·자동 검증 및 사용자 기본 확인 완료, 최종 기기 수용·제출 준비 중 · 구현 기준: PR #102
>
> 아래 상위 추적 Issue 6개와 세부 Issue 31개로 진행을 관리한다. **기한 및 담당자는 임의로 정하지 않는다.** 최신 근거는 [현재 구현·검증 현황](../PROJECT_STATUS.md)과 [0.1.11 기기 QA](../verification/Device_QA_0.1.11_2026-11-28.md)를 따른다. 기능 구현과 전체 수용 완료를 구분한다.

| 단계 | 현재 구현·추적 상태 |
| --- | --- |
| M0 | 기반 구축 및 CI 구성, 상위 #2 CLOSED |
| M1 | 인증·학기·시간표·수업 상세·강좌 연결 구현, 상위 #3 OPEN |
| M2 | 학습 목록·필터·상세·영상 링크 구현, 상위 #4 OPEN |
| M3 | 공지 조회·검색·분야·원문 이동 구현, 상위 #5 OPEN |
| M4 | 요약·주간 시간표 두 위젯과 설정·갱신·이동 구현, 상위 #6 OPEN |
| M5 | 자동 검사·0.1.11 인계 및 사용자 기본 확인, #7/#39/#40 OPEN: 기기별 수용·최종 시연 자료 남음 |

## 진행·완료 판정 정책

1. 각 세부 작업은 해당 Issue를 기준으로 실행한다. PR에는 해당 Issue를 연결하고 변경점·실행한 테스트·미검증 항목을 남긴다.
2. 상위 추적 Issue는 연결된 모든 작업이 수용 기준을 충족한 뒤 닫는다. 코드가 없는데 문서 완료만으로 구현 완료 처리하지 않는다.
3. 확인된 요구사항·5개 서브시스템·17개 기능 모듈·7개 도메인 클래스를 임의 변경하지 않는다.
4. 단일 Android `:app`와 Feature-first / Clean Architecture / MVVM / Repository 책임 경계를 유지한다.
5. 원본 성공/정상 0건/부분 성공/실패 구별, 사용자·로그인 세대·선택 학기·범위·요청 순번 격리, 로그아웃과 캐시 쓰기 경합 차단을 모든 관련 작업에 적용한다.
6. 비밀번호·토큰·쿠키·원본 개인 학사정보를 소스·로그·GitHub에 넣지 않는다. 외부 API 이용 조건 및 미검증 행위는 별도 검토한다.
7. 모든 완료 보고에 빌드·테스트 실행 여부와 실제 결과를 구별해 적는다.

## 선행 PoC 당시 기록과 주의사항

아래는 초기 PoC의 기준 기록이다. 영상 수집·시간표 파서·강좌 연결의 이후 수정과 최신 확인은 [현재 현황](../PROJECT_STATUS.md)을 참고한다.

- PoC PR [#1](https://github.com/ID4372/ssu-learning-schedule/pull/1)은 2026-11-17 `main`에 병합되었다. JVM PoC의 최소 JDK는 21이며 Linux JDK 21·Windows CMD JDK 21/23 및 JDK 17 사전 거부 CI가 통과했다. 실제 앱 구현·Android 실기기 검증 완료를 의미하지 않는다.
- 사용자 제공 익명 최종 집계: 7개 LMS 과목, 15개 시간표 세션, 2개 과제 마감 공식 UI 대조 일치. 자동 이름 매칭 0/15, 사용자 수동 확인 15/15. 이는 **범용 자동 식별자 매핑을 입증하지 않는다**.
- 공식 LMS에 활성 영상이 있으나 TODO 결과는 영상 0건이므로 M2.1에서 원인과 지원 범위를 다시 검증한다.
- 실계정 PoC 성공 ≠ Android 실기기/인증 복원/백그라운드 동기화 성공.
- M0.1 산출물: [개발 기준·PoC 검증 결과 인계](../verification/02_M0_1_PoC_인계.md). 사용자 최종 익명 집계, 과거 CI와 이번 문서 검증, 후속 미검증 범위를 구분한다. 앱 기능 및 M0 전체 완료를 뜻하지 않는다.

## 추적 체계

### [M0 — Android 프로젝트 기반 구축](https://github.com/ID4372/ssu-learning-schedule/issues/2)

**완료 게이트:** assembleDebug + 기기/에뮬레이터 기본 실행 + 테스트 기록

| 작업 | 내용 | Issue |
|---|---|---|
| M0.1 | 개발 기준·PoC 결과 인계 | [#8](https://github.com/ID4372/ssu-learning-schedule/issues/8) |
| M0.2 | Android Gradle/Kotlin/Compose 프로젝트 | [#9](https://github.com/ID4372/ssu-learning-schedule/issues/9) |
| M0.3 | 도메인·패키지 경계 | [#10](https://github.com/ID4372/ssu-learning-schedule/issues/10) |
| M0.4 | 기본 Navigation | [#11](https://github.com/ID4372/ssu-learning-schedule/issues/11) |
| M0.5 | 기본 테스트·CI | [#12](https://github.com/ID4372/ssu-learning-schedule/issues/12) |

### [M1 — 계정 연동 및 수업·시간표](https://github.com/ID4372/ssu-learning-schedule/issues/3)

**완료 게이트:** 실제 학교 원본 대조 + 오류/0건/캐시/학기/인증 경계 테스트

| 작업 | 내용 | Issue |
|---|---|---|
| M1.1 | 로그인·인증·로그아웃 | [#13](https://github.com/ID4372/ssu-learning-schedule/issues/13) |
| M1.2 | 학기 목록·전환 | [#14](https://github.com/ID4372/ssu-learning-schedule/issues/14) |
| M1.3 | LMS/u-SAINT 시간표 어댑터 | [#15](https://github.com/ID4372/ssu-learning-schedule/issues/15) |
| M1.4 | 과목 대응 정책 | [#16](https://github.com/ID4372/ssu-learning-schedule/issues/16) |
| M1.5 | Room 캐시·동기화 | [#17](https://github.com/ID4372/ssu-learning-schedule/issues/17) |
| M1.6 | 주간 시간표·수업 상세 | [#18](https://github.com/ID4372/ssu-learning-schedule/issues/18) |
| M1.7 | 현재·다음 수업·강좌 연결 | [#19](https://github.com/ID4372/ssu-learning-schedule/issues/19) |

### [M2 — LMS 학습 일정](https://github.com/ID4372/ssu-learning-schedule/issues/4)

**완료 게이트:** 과제 마감/URL 공식 UI 대조 + 영상 누락 원인 및 지원 범위 확인

| 작업 | 내용 | Issue |
|---|---|---|
| M2.1 | 과제·영상 조회 경로 | [#20](https://github.com/ID4372/ssu-learning-schedule/issues/20) |
| M2.2 | 학습 캐시·식별자 | [#21](https://github.com/ID4372/ssu-learning-schedule/issues/21) |
| M2.3 | KST 마감 해석·정렬 | [#22](https://github.com/ID4372/ssu-learning-schedule/issues/22) |
| M2.4 | 학습 목록·필터 | [#23](https://github.com/ID4372/ssu-learning-schedule/issues/23) |
| M2.5 | 학습 상세·원문 이동 | [#24](https://github.com/ID4372/ssu-learning-schedule/issues/24) |

### [M3 — 학교 공지](https://github.com/ID4372/ssu-learning-schedule/issues/5)

**완료 게이트:** 운영 REST 원본과 출처/분류/링크 대조; 게시일을 마감으로 대체하지 않음

| 작업 | 내용 | Issue |
|---|---|---|
| M3.1 | ssuMCP REST 연동 | [#25](https://github.com/ID4372/ssu-learning-schedule/issues/25) |
| M3.2 | 공지 캐시·S07 | [#26](https://github.com/ID4372/ssu-learning-schedule/issues/26) |
| M3.3 | 분야 필터·정렬 | [#27](https://github.com/ID4372/ssu-learning-schedule/issues/27) |
| M3.4 | 공지 원문·홈 카드 | [#30](https://github.com/ID4372/ssu-learning-schedule/issues/30) |

### [M4 — Android 홈 화면 위젯](https://github.com/ID4372/ssu-learning-schedule/issues/6)

**완료 게이트:** 실기기 위젯/갱신/로그아웃/상세 이동; 7일·1/2/4개·'그 외 N개'

| 작업 | 내용 | Issue |
|---|---|---|
| M4.1 | Glance 기본 위젯 | [#31](https://github.com/ID4372/ssu-learning-schedule/issues/31) |
| M4.2 | 표시 옵션 DataStore | [#32](https://github.com/ID4372/ssu-learning-schedule/issues/32) |
| M4.3 | 수업·마감 요약 | [#33](https://github.com/ID4372/ssu-learning-schedule/issues/33) |
| M4.4 | 갱신·오류·로그아웃 | [#34](https://github.com/ID4372/ssu-learning-schedule/issues/34) |
| M4.5 | 딥링크·콜드 스타트 | [#35](https://github.com/ID4372/ssu-learning-schedule/issues/35) |

### [M5 — 통합 검증 및 시연 준비](https://github.com/ID4372/ssu-learning-schedule/issues/7)

**완료 게이트:** 전체 17모듈 실증 자료 + 재현 빌드·문서·미해결 제약 명시

| 작업 | 내용 | Issue |
|---|---|---|
| M5.1 | 요구사항 회귀 | [#36](https://github.com/ID4372/ssu-learning-schedule/issues/36) |
| M5.2 | 경합·세대 테스트 | [#37](https://github.com/ID4372/ssu-learning-schedule/issues/37) |
| M5.3 | 원본·보안·정책 검증 | [#38](https://github.com/ID4372/ssu-learning-schedule/issues/38) |
| M5.4 | 실기기·성능·Lint | [#39](https://github.com/ID4372/ssu-learning-schedule/issues/39) |
| M5.5 | APK·시연·문서 | [#40](https://github.com/ID4372/ssu-learning-schedule/issues/40) |

## 기존 설계와의 대응

| 단계 | 기존 기능 모듈 | 화면 |
|---|---|---|
| M0 | 모든 기능의 공통 기반, 실제 기능 완료 아님 | 기본 진입점 |
| M1 | 01~07 | S01·S02(수업)·S03·S04·S08(학기) |
| M2 | 08~10 | S05·S06·S02(학습) |
| M3 | 11~13 | S07·S02(공지) |
| M4 | 14~17 | S09·S08(위젯 설정) |
| M5 | 전체 01~17 | S01~S09 |

## GitHub 기준 문서

- [요구사항](../requirements/requirements.md)
- [아키텍처 4단계 점진적 구현 순서](../architecture/아키텍처_설계.md)
- [17개 모듈 및 6개 통합 확정 정책](../implementation/모듈별_구현_설계.md)
- [도메인 모델 개발 기준본](../domain/도메인_모델_개발_기준본.md)
- [화면설계서 V2](../ux/screen-specs/README.md)
- [코딩 표준](../implementation/코딩_표준.md)
- [LMS-API 정적 검토](../verification/01_LMS_API_정적_검토.md)

## 현황

- M0~M5 상위 추적 Issue 6개 생성, M0.1~M5.5 세부 Issue **31개** 생성.
- 중복으로 생성된 #28, #29는 원본 #26, #27과 중복이므로 닫고 로드맵에서 제외했다.
- PR #102의 6개 작업 커밋이 `main`에 병합됐다. 현재 버전은 0.1.11(12)이며 최종 기기 수용과 제출 자료 정리를 계속한다.
