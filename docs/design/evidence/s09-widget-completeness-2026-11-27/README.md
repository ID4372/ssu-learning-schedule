# 위젯 구성 누락 보완 — 최종 네이티브 캡처

2026-11-27, API 36 에뮬레이터. 학교 계정·실제 학습 기록 없이 합성 데이터만 사용했다. Glance RemoteViews를 Android 화면에 붙인 뒤 PixelCopy로 캡처했다. 밀도 2배, 기본 글자 배율 1.0이다.

| 구성 | 크기(dp) | 캡처 |
| --- | --- | --- |
| 요약 소형 | 110×110 | [Light](small-light.png), [Dark](small-dark.png) |
| 요약 중형 | 220×170 | [Light](medium-light.png), [Dark](medium-dark.png) |
| 요약 대형 | 280×260 | [Light](large-light.png), [Dark](large-dark.png) |
| 주간 시간표 | 370×430 | [Light](weekly-light.png), [Dark](weekly-dark.png) |
| 학습 전용 중형 | 220×170 | [화면](learning-only-medium.png) |
| 학습 전용 소형 | 110×110 | [화면](learning-only-small.png) |
| 로그인 필요 | 220×170 | [화면](login-required.png) |
| 학기 선택 필요 | 220×170 | [화면](semester-required.png) |
| 표시할 일정 없음 | 220×170 | [화면](no-upcoming.png) |
| 이전 저장 일정 | 220×170 | [화면](previous-cache.png) |
| 중간 크기 중형 | 210×160 | [화면](actual-medium-210x160.png) |
| 중간 크기 대형 | 260×240 | [화면](actual-large-260x240.png) |
| 글자 배율 1.5 | 220×170 | [화면](learning-font-150.png) |
| 높이를 늘린 시간표 | 370×650 | [화면](weekly-tall.png) |

총 18개 위젯 화면에서 기대한 텍스트 존재와 세로 잘림을 검사했다. [실행 결과](instrumentation.txt)는 `OK (2 tests)`로, 위젯 18개 상태를 검사하는 테스트와 앱 자정 스크롤 테스트를 함께 실행한 결과다. [잘림 목록](issues.txt)은 비어 있다. 기본 크기와 상태별 구성을 Figma의 해당 프레임에 대조했다. Android 글꼴 줄 높이 차이에 맞춘 간격 조정과 사용자가 확정한 시간표의 과목명·강의실 표시를 반영했다.

이후 사용자 요청으로 주간 시간표 캡처는 빈 저녁 시간을 포함하는 **09~24시 범위**로 갱신했다. Figma의 기존 09~19시 범위와는 의도적으로 다르다. [시간 범위 수정·검증 기록](../../../verification/Timetable_evening_hours_2026-11-27.md).

에뮬레이터의 화면 캡처이며 삼성 홈 화면의 실제 위젯 배치·탭 동작 검증을 대신하지 않는다. [상세 변경·검증 기록](../../../verification/S09_widget_completeness_2026-11-27.md).
