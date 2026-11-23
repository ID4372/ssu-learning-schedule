# S02 개선 검증 재현

기준 커밋 `e31445d`, 수정 후 작업 트리. 운영 로그인·학교 서버 호출 없이 합성 fixture를 사용한다.

## 빌드

로컬 JDK 23으로 Gradle을 실행하고 프로젝트의 17 toolchain을 사용했다. `ANDROID_HOME`은 로컬 SDK를 지정했다. 저장소 설정이나 의존성 버전은 변경하지 않았다.

```powershell
./gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug --max-workers=2 --console=plain
git diff --check
```

`build-polish-review.log`가 최종 소스의 결과다. 앞선 `build-polish.log`와 `build-polish-final.log`는 중간 실행 기록이다. D8 metadata 경고는 stack trace가 길지만 빌드 실패와 구별한다.

## 계측

Pixel_8_Pro / API 36 / 1344×2992 / 480dpi / OS font_scale 1.0 / read-only AVD. 빌드 종료 후 Gradle daemon을 중지해 호스트 메모리를 확보하고 실행한다.

```powershell
emulator -avd Pixel_8_Pro -no-window -read-only -no-snapshot -no-audio -port 5554
adb -s emulator-5554 install -r app/build/outputs/apk/debug/app-debug.apk
adb -s emulator-5554 install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s emulator-5554 shell am instrument -w -e class 'kr.ac.ssu.learningschedule.app.home.HomePolishUiTest,kr.ac.ssu.learningschedule.feature.timetable.HomePolishNavigationTest,kr.ac.ssu.learningschedule.feature.timetable.HomeClassesUiTest,kr.ac.ssu.learningschedule.feature.notice.NoticeLinksHomeUiTest,kr.ac.ssu.learningschedule.feature.learning.LearningNavigationUiTest' kr.ac.ssu.learningschedule.test/androidx.test.runner.AndroidJUnitRunner
adb -s emulator-5554 pull /sdcard/Android/data/kr.ac.ssu.learningschedule/files/ui-polish docs/design/evidence
```

`HomePolishNavigationTest`는 기존 WeeklyTimetableUiTest의 합성 인증·Room·학교 공지 fixture를 보존해 분리한 S02용 harness다. 실제 AuthenticatedNavHost와 하단 탭을 렌더하고 수업 판단 시계는 이전 캡처와 같은 `2026-11-15T22:20:00Z`에 고정한다. 성공 메타데이터는 매 실행 시각이므로 이전 캡처와 값이 다를 수 있다.

캡처는 `onRoot().captureToImage()`로 시스템 UI를 제외한다. 320dp 변형은 LocalDensity로 글자 배율만 1.3/1.5/2.0으로 바꾼다. OS 설정 자체를 변경한 테스트가 아니다. 합성 일정은 공식 학교 일정이나 실제 제출 가능성을 나타내지 않는다.

초기 낮은 메모리 AVD에서 계측 결과 없이 `Process crashed`가 발생했다. 시스템 재시작 로그도 있었으며 이를 앱 테스트의 합격으로 처리하지 않는다. 후속 정상 환경 결과와 구별한다.
