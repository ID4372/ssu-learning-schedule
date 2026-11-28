# 화면설계서 V2 — 숭실대학교 학습 일정 앱

> **상태:** 2026-11-13 기준 **1차 개발 기준본**. 실제 구현·사용성 평가 결과에 따라 개정 가능.
> **형식:** Figma 원본(편집 가능)과 GitHub 화면별 Markdown·PNG(게시 당시 스냅샷).
> **스타일:** V2 당시의 저충실도 와이어프레임. 이후 V3/V3.1과 사용자 승인 수정이 구현됐다.
> **현재 버전:** [0.1.11 구현·검증 현황](../../PROJECT_STATUS.md). 아래 V2의 문구·그림을 현행 앱 캡처로 해석하지 않는다.

[Figma에서 전체 화면설계서 열기](https://www.figma.com/design/79rhrYhE0lCgZQRw2HJGi4)

## 화면 목록

| ID | 화면 | 화면설계서 | Figma 편집 화면 |
|---|---|---|---|
| S01 | 로그인 | [명세·이미지](./S01.md) | [Figma](https://www.figma.com/design/79rhrYhE0lCgZQRw2HJGi4?node-id=8-18) |
| S02 | 홈 대시보드 | [명세·이미지](./S02.md) | [Figma](https://www.figma.com/design/79rhrYhE0lCgZQRw2HJGi4?node-id=9-30) |
| S03 | 주간 시간표 | [명세·이미지](./S03.md) | [Figma](https://www.figma.com/design/79rhrYhE0lCgZQRw2HJGi4?node-id=9-86) |
| S04 | 수업 상세 | [명세·이미지](./S04.md) | [Figma](https://www.figma.com/design/79rhrYhE0lCgZQRw2HJGi4?node-id=9-138) |
| S05 | 학습 일정 | [명세·이미지](./S05.md) | [Figma](https://www.figma.com/design/79rhrYhE0lCgZQRw2HJGi4?node-id=9-197) |
| S06 | 학습 항목 상세 | [명세·이미지](./S06.md) | [Figma](https://www.figma.com/design/79rhrYhE0lCgZQRw2HJGi4?node-id=9-249) |
| S07 | 학교 공지 | [명세·이미지](./S07.md) | [Figma](https://www.figma.com/design/79rhrYhE0lCgZQRw2HJGi4?node-id=9-306) |
| S08 | 설정 | [명세·이미지](./S08.md) | [Figma](https://www.figma.com/design/79rhrYhE0lCgZQRw2HJGi4?node-id=9-361) |
| S09 | Android 홈 위젯 | [명세·이미지](./S09.md) | [Figma](https://www.figma.com/design/79rhrYhE0lCgZQRw2HJGi4?node-id=9-415) |

## 유지·갱신 원칙

- 화면설계서는 **화면 개요, 구성 요소 ID, 사용자 조작과 이동, 상태·예외, 관련 요구사항**을 포함하며, 각 `.md`의 설명은 1차 확정한 Figma 화면설계서의 문구를 옮긴 것이다.
- `images/S01.png`부터 `images/S09.png`까지는 GitHub 브라우저에서 바로 확인할 수 있는 **화면별 정적 캡처**다. Figma를 수정하더라도 이 이미지와 Markdown은 자동 동기화되지 않는다.
- 실제로 **편집 가능한 원본 파일은 Figma**에 있다. GitHub에 Figma 고유 편집 파일을 그대로 복사한 것은 아니다.
- V2 문서 작성 당시에는 디자인 시스템·실데이터·실기기 레이아웃을 확정하지 않았다. 이후 [V3/V3.1 승인 기록](../../design/UI_UX_V3_최종확정_구현인계_2026-11-23.md)과 [최신 화면 보완](../../verification/Compact_timetable_LMS_2026-11-28.md)으로 이어지며, Figma와 구현의 완전한 픽셀 일치를 선언하지 않는다.
- 기존 요구사항·IA·User Flow·도메인·아키텍처와 다른 요구가 생기면 이 문서와 상위 설계 문서를 함께 검토한다.

## 관련 설계 자료

- [요구사항](../../requirements/requirements.md)
- [IA 정보구조](../ia/IA_정보구조.md)
- [User Flow](../user-flow/UserFlow_개발_기준본.md)
- [도메인 모델](../../domain/도메인_모델_개발_기준본.md)
- [아키텍처](../../architecture/아키텍처_설계.md)
- [기존 와이어프레임](../wireframes/Wireframe_개발_기준본.md) — 변경하지 않고 별도 보존
