# 합성 UI 캡처 재현 기록

기준: `e31445d06cb6f877bd440223346bdaf0d0b475ff`, 2026-11-23. 운영 계정·서버 호출 없이 기존 테스트 fixture를 재사용한다. 캡처는 전체 회귀 테스트가 아니다.

## 임시 harness 구성

1. `app/src/androidTest/java/kr/ac/ssu/learningschedule/feature/timetable/WeeklyTimetableUiTest.kt`를 같은 디렉터리의 `UiDesignTimetableCaptureTest.kt`로 복사하고 class 이름을 바꾼다. 기존 private helper `prepare()` 및 합성 auth/Room/notices를 그대로 사용한다.
2. [시간표 추가 메서드](capture-timetable-methods.kt.txt)를 class 마지막에 삽입한다. 원본에 이미 있는 import와 helper를 사용한다.
3. `feature/learning/LearningScreenTest.kt`를 같은 디렉터리의 `UiDesignLearningCaptureTest.kt`로 복사하고 class 이름을 바꾼다. `import androidx.compose.ui.graphics.asAndroidBitmap`을 추가하고 [학습 추가 메서드](capture-learning-methods.kt.txt)를 삽입한다.
4. 임시 파일의 한글 문자열은 UTF-8로 저장한다. Windows PowerShell에서 Python으로 pipe할 경우 `$OutputEncoding = [System.Text.UTF8Encoding]::new($false)`를 명시한다. 최초 진단 실행은 이 설정 없이 만든 보조 selector 때문에 실패했으며 UTF-8 수정 후 성공했다.

## 실행

경로는 로컬 SDK 위치에 맞춰 설정한다. 아래 실행 전 연결 기기를 확인하고 새 read-only 에뮬레이터를 사용한다. Windows에서 백그라운드 실행은 `Start-Process -WindowStyle Hidden`을 사용했다.

```powershell
emulator -avd Pixel_8_Pro -no-window -read-only -no-snapshot -no-audio -port 5554
.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest --console=plain
adb -s emulator-5554 install -r app/build/outputs/apk/debug/app-debug.apk
adb -s emulator-5554 install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s emulator-5554 shell am instrument -w -e class 'kr.ac.ssu.learningschedule.feature.timetable.UiDesignTimetableCaptureTest#captureDesign,kr.ac.ssu.learningschedule.feature.learning.UiDesignLearningCaptureTest#captureDesign' kr.ac.ssu.learningschedule.test/androidx.test.runner.AndroidJUnitRunner
adb -s emulator-5554 pull /sdcard/Android/data/kr.ac.ssu.learningschedule/files/ui-design docs/design/evidence
```

S01은 MainActivity를 미로그인으로 기동하고 `adb exec-out screencap -p`의 바이너리 출력을 Python `subprocess.check_output`으로 저장했다. PowerShell의 텍스트 리다이렉션으로 PNG를 저장하지 않는다. S01만 상태 표시줄/시스템 내비게이션을 포함한다. 다른 이미지는 `compose.onRoot().captureToImage()`여서 시스템 UI는 포함하지 않는다.

테스트 완료 후 이번에 만든 임시 harness 두 파일만 삭제했다. 원본 테스트·앱 소스는 수정하지 않았다. 에뮬레이터도 작업 종료 시 종료했다. 원본 PNG는 캡처 그대로이며 `runtime-contact.png`만 Pillow로 비율 유지 축소/배열했다. 이미지의 fixture 일정과 성공 시각은 서로 다른 시계에서 나온 값이므로 운영 일정으로 해석하지 않는다.

## 관찰 범위

- AVD Pixel_8_Pro, API 36, 1344×2992px, density 480dpi, font_scale 1.0, Light.
- S02의 합성 15세션은 충돌/요일/가로 탐색 검증용이고 수업이 실제로 존재한다는 뜻이 아니다. 고정 시계 KST 2026-11-16 07:20.
- S05는 content 단독, 식별 불가 2항목, `dueAt == now` 경계. 앱바·탭·유효한 상세 진입까지 확인한 화면이 아니다.
- Figma S02 PNG는 연결 도구 `get_screenshot`의 노드 `9:30` 렌더. 나머지 시각 참조는 기존 `docs/ux/screen-specs/images/S01.png`~`S09.png`.
- `proposed-direction.svg`는 수작업 벡터 도식이다. 현행 화면의 픽셀 수정 이미지나 실행 가능한 프로토타입이 아니다.
