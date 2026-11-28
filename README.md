<p align="center">
  <img src="docs/assets/project-logo.svg" width="144" alt="숭실 학습 일정 프로젝트 로고">
</p>

# ssu-learning-schedule

숭실대학교의 시간표·학습 일정·학교 공지를 확인하는 Android 앱입니다.

**현재 버전: 0.1.11(12)** · [현재 구현·검증·남은 작업](docs/PROJECT_STATUS.md) · [전체 문서 안내](docs/README.md)

## Android 프로젝트

- [Android 빌드 환경 및 실행 안내](docs/implementation/android-build-environment.md) — `:app` + 패치한 `:lms-api`, JDK 17, 고정 도구 버전, SDK 설치·빌드·기동 명령
- [M0.2 로컬 검증 기록](docs/verification/03_M0_2_Android_빌드_검증.md) — 빌드·앱 기동 결과와 M0.3 인계 범위

저장소 루트에서 `./gradlew.bat assembleDebug`(Windows) 또는 `sh ./gradlew assembleDebug`(macOS/Linux)를 실행합니다. JDK 17과 Android SDK 설정은 위 안내를 참고하세요. `poc/`는 별도 검증 프로젝트입니다.

## 시연용 APK 및 인수 검증 (M5.5 진행 중)

- [0.1.10~0.1.11 기기 QA 수정·검증 기록](docs/verification/Device_QA_0.1.11_2026-11-28.md) — 시간표 비율·연속 교시·강의실 표시, LMS 강좌 연결, 로컬 검사와 사용자 확인 범위
- [시간표 빈 모서리·파싱 분류 보강](docs/verification/M5_시간표_빈_모서리_파서_보강_2026-11-26.md) — 사용자 PARSE 보고 후 엄격한 표 구조 검증과 오류 저장 계약, 기기 QA 업데이트 및 남은 확인
- [실기기 발견 문제 수정·재검증 안내](docs/verification/M5_실기기_발견_문제_수정_2026-11-26.md) — 로그인 세션 보호 저장·조회 병행·과제 메타데이터·시간표 파서 보강, 기존 앱과 별도로 설치하는 QA APK와 남은 실기기 확인
- [실기기 연결 전 완료 점검](docs/verification/M5_실기기_연결_전_완료_점검_2026-11-25.md) — 공개 원본 대조·분석 전송 제거·백업 9개 영역·TLS 합성 검사 및 남은 기기/실계정 수용
- [M5.5 시연용 APK·릴리스/인수 준비](docs/verification/M5_5_시연_APK_인수_준비_2026-11-25.md) — 빌드·GitHub Actions APK 다운로드 및 SHA-256 확인, 설치 안내, S01~S09 시연 체크리스트와 미검증 한계
- [M5.4 실기기 검증 계획](docs/verification/M5_4_실기기_성능_위젯_검증_계획.md) — 앱 첫 화면/위젯 2초 목표, 두 위젯, 절전·재부팅·접근성 등 13개 실제 기기 점검 시나리오
- Android CI는 `app-debug.apk`와 `BUILD_INFO.txt`를 설치·QA용 아티팩트로 게시하도록 설정되어 있습니다. **Debug 빌드**이며 릴리스용 서명 앱이나 기기 검증 완료를 뜻하지 않습니다.
- 물리 기기·학교 실계정 검증을 실행하지 못한 항목은 `UNVERIFIED`로 기록하고 Issue [#39](https://github.com/ID4372/ssu-learning-schedule/issues/39)와 [#40](https://github.com/ID4372/ssu-learning-schedule/issues/40)에서 계속 추적합니다.

## 설계 문서

- [화면설계서 V2 (9개 화면)](docs/ux/screen-specs/README.md) — 화면별 이미지와 기능 명세 (1차 개발 기준본)
- [Figma 원본](https://www.figma.com/design/79rhrYhE0lCgZQRw2HJGi4) — 편집 가능한 화면설계서


## UI/UX 최종 확정 디자인 (2026-11-23)

- [S01~S09 V3·V3.1 최종 확정 및 Android 구현 인계](docs/design/UI_UX_V3_최종확정_구현인계_2026-11-23.md) — 화면별 Figma 링크, 디자인 규칙, S08 설정, S09 요약·시간표 위젯, 미구현 항목 및 검증 과제
- [Figma 화면 PNG·SVG 전체 48파일](docs/design/figma-exports/README.md) — 확정 시안 24종, 화면별 Light/Dark 및 요약·주간 시간표 위젯
- [Figma 전체 원본](https://www.figma.com/design/79rhrYhE0lCgZQRw2HJGi4) · [S09 주간 시간표 위젯 Light/Dark](https://www.figma.com/design/79rhrYhE0lCgZQRw2HJGi4?node-id=94-307)
- [기존 UI 개선 구현 기록](docs/design/UI_디자인_개선_2단계_구현_결과.md) — 공통 디자인 시스템 및 S02 일부 구현·테스트 결과

> V2 화면설계서와 2026-11-23 Figma V3/V3.1은 당시의 설계·승인 기록입니다. S01~S09 화면과 두 위젯은 구현되어 있으며 이후 사용자가 승인한 로고·아이콘·문구·시간표 비율 수정도 반영됐습니다. 실제 반영 범위와 남은 기기 수용은 [현재 현황](docs/PROJECT_STATUS.md)을 기준으로 확인합니다.

## 구현 준비 문서

- [17개 모듈별 구현 설계 및 통합 후 6개 확정 정책](docs/implementation/모듈별_구현_설계.md) — 설계 대응표, 데이터 일관성·동기화·의존성 정책
- [Kotlin 코딩 표준 및 AI 협업·품질 관리 기준](docs/implementation/코딩_표준.md) — 명명·주석·Lambda 최소화·검증 원칙
- [LMS-API 공개 소스 정적 검토 및 Android PoC 체크리스트](docs/verification/01_LMS_API_정적_검토.md) — 확인된 데이터 필드, 과목 매핑 위험, 실계정 검증 계획
- [M0.1 개발 기준·PoC 검증 결과 인계](docs/verification/02_M0_1_PoC_인계.md) — PoC PR #1 병합·JDK 21 기준, 사용자 최종 익명 집계, 검증 한계와 후속 검증

> 아래 설계 문서는 책임·요구사항 기준을 보존합니다. 단계별 보고서의 테스트 개수·실패·미실행 문구는 해당 기록의 날짜에 한정하며, 최신 검사와 실제 기기 수용 여부는 [현재 현황](docs/PROJECT_STATUS.md)에서 구분합니다.
