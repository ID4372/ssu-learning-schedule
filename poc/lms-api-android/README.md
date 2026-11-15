# Android 소비자 의존성 빌드 PoC

우리 앱 전체를 구현하지 않고도 공개 `LMS-API 1.6.13`의 **Android AAR 변형을 실제 Gradle Android 프로젝트에 넣어 APK를 컴파일할 수 있는지** 확인한다.

- Kotlin 2.4.0 / AGP 8.13.0 / Android compileSdk 36 / Gradle 9.5.0 / Java 21 (검증 환경 한정)
- 최저 버전 24: 원 라이브러리의 공개 Gradle 설정 기준
- 콜백 공개 API의 타입과 메서드 참조만 유지한다.
- **실제 로그인·학교 데이터 조회는 발생하지 않는다.**
- 프로젝트는 업무 앱 `:app`의 코드나 합의된 구조를 변경하지 않는다.

재현 방법(해당 SDK와 Gradle 설치 환경):

```bash
cd poc/lms-api-android
gradle assembleDebug --no-daemon
```

GitHub Actions 자동 실행: [Android LMS-API PoC](../../.github/workflows/android-lms-api-poc.yml)

통과 판정은 **Android 의존성과 컴파일 호환성에 한정**한다. 실기기 작동, Android 버전별 호환, 인증 세션, API 실데이터 품질은 별도로 검증해야 한다.
