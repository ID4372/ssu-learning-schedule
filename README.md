# ssu-learning-schedule

## Android 프로젝트

- [Android 빌드 환경 및 실행 안내](docs/implementation/android-build-environment.md) — 단일 `:app`, JDK 17, 고정 도구 버전, SDK 설치·빌드·기동 명령
- [M0.2 로컬 검증 기록](docs/verification/03_M0_2_Android_빌드_검증.md) — 빌드·앱 기동 결과와 M0.3 인계 범위

저장소 루트에서 `./gradlew.bat assembleDebug`(Windows) 또는 `sh ./gradlew assembleDebug`(macOS/Linux)를 실행합니다. JDK 17과 Android SDK 설정은 위 안내를 참고하세요. `poc/`는 별도 검증 프로젝트입니다.

## 설계 문서

- [화면설계서 V2 (9개 화면)](docs/ux/screen-specs/README.md) — 화면별 이미지와 기능 명세 (1차 개발 기준본)
- [Figma 원본](https://www.figma.com/design/79rhrYhE0lCgZQRw2HJGi4) — 편집 가능한 화면설계서

## 구현 준비 문서

- [17개 모듈별 구현 설계 및 통합 후 6개 확정 정책](docs/implementation/모듈별_구현_설계.md) — 설계 대응표, 데이터 일관성·동기화·의존성 정책
- [Kotlin 코딩 표준 및 AI 협업·품질 관리 기준](docs/implementation/코딩_표준.md) — 명명·주석·Lambda 최소화·검증 원칙
- [LMS-API 공개 소스 정적 검토 및 Android PoC 체크리스트](docs/verification/01_LMS_API_정적_검토.md) — 확인된 데이터 필드, 과목 매핑 위험, 실계정 검증 계획
- [M0.1 개발 기준·PoC 검증 결과 인계](docs/verification/02_M0_1_PoC_인계.md) — PoC PR #1 병합·JDK 21 기준, 사용자 최종 익명 집계, 검증 한계와 후속 검증

> 설계 검토 및 구현 정책 합의 문서이며, 소스 코드 구현·빌드·학교 실계정 연동·기기 테스트 완료를 의미하지 않습니다.
