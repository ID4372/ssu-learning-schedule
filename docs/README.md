# 문서 안내

현재 버전과 남은 작업은 **[현재 구현·검증 현황](PROJECT_STATUS.md)**에서 확인한다. 기준 버전은 0.1.11(12), 구현 병합은 PR #102다.

| 목적 | 문서 |
| --- | --- |
| 현재 동작·검증·남은 수용 | [프로젝트 현황](PROJECT_STATUS.md) |
| 빌드·설치·검사 명령 | [Android 빌드 환경](implementation/android-build-environment.md) |
| 최신 APK·사용자 확인·과정별 증거 | [0.1.11 기기 QA](verification/Device_QA_0.1.11_2026-11-28.md) |
| 실행 단계·추적 Issue | [개발 로드맵](planning/implementation-roadmap.md) |
| 기능 요구사항 | [31개 요구사항](requirements/requirements.md) |
| 구조와 책임 | [아키텍처](architecture/아키텍처_설계.md), [7개 도메인 모델](domain/도메인_모델_개발_기준본.md), [17개 모듈 설계](implementation/모듈별_구현_설계.md) |
| 화면 기준·변경 이력 | [화면설계서 V2 안내](ux/screen-specs/README.md), [Figma V3/V3.1 승인 기록](design/UI_UX_V3_최종확정_구현인계_2026-11-23.md), [최신 화면 수정](verification/Compact_timetable_LMS_2026-11-28.md) |
| 최종 기기 수용 절차 | [기기 검증 계획](verification/M5_4_실기기_성능_위젯_검증_계획.md), [시연 인수 준비의 초기 기록](verification/M5_5_시연_APK_인수_준비_2026-11-25.md) |

`design/`와 `verification/`의 날짜·단계별 보고서는 당시의 승인·구현·검사 이력이다. 과거 기록을 최신 결과로 덮어쓰지 않는다. 현재 상황을 해석할 때는 `PROJECT_STATUS.md`와 가장 최근의 후속 검증을 함께 확인한다. `poc/`의 독립 실험 결과는 Android 앱 전체의 수용 결과와 구분한다.
