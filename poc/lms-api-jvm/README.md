# LMS-API PoC — 인증 없는 JVM 검증

## 목적

우리 Android 프로젝트에 LMS-API를 적용하기 전에 **공개 배포물의 의존성 해결, 공개 API 시그니처, 필수 데이터 모델**을 검증한다. **실제 숭실대학교 로그인이나 서버 응답의 정상 동작을 증명하는 테스트가 아니다.**

- 의존성: `io.github.chlwhdtn03:lms:1.6.13` (공식 README 기준)
- Kotlin JVM: `2.4.0`, Java: `21`, Gradle: `9.5.0` (검증 환경; 앱 프로젝트 전체의 버전 확정이 아님)
- 컴파일 시 공개 API: `loginLMS`, `getTerms`, `getTodoList`, `getTimetable`
- 합성 데이터: `TodoList`의 유형·마감일·링크·식별자, `TimetableCell`의 요일·시간·강의실
- 실제 계정·비밀번호·토큰·쿠키가 필요한 테스트 **없음**
- 테스트 중 학교 서버·외부 분석 서비스 **요청 없음**

## 재현 방법

Java 21, Gradle 9.5.0을 설치한 환경:

```bash
cd poc/lms-api-jvm
gradle test --no-daemon
```

[GitHub Actions](../../.github/workflows/lms-api-poc.yml)은 이 소비자 테스트와 함께 공개 LMS-API 저장소의 `./gradlew :library:jvmTest`도 실행하도록 구성한다. 업스트림 저장소는 재현 가능하도록 특정 커밋에 고정한다. 별도 자격 증명은 전달하지 않는다.

## 성공 판정 범위

- **통과해도 알 수 없는 항목:** 실제 로그인·학기 조회·과제/영상 마감일의 정확성·링크 유효성·같은 과목의 U-Saint/LMS 식별자 대응·로그아웃 레이스·Android 실제 AAR/Glance/WorkManager.
- **근거가 되는 항목:** 공개 API가 컴파일되는지, Maven Central에서 라이브러리를 받아올 수 있는지, 데이터 필드가 변경되지 않았는지.
- **현재 공개 데이터 모델에서 발견한 위험:** `TimetableCell`에는 LMS `Subject.id`에 대응하는 고유 ID가 노출되지 않는다. 이름 매칭을 사실로 가정하지 않는다.
- **마감 시각 주의:** `due_date`, `due_at`, `submission_deadline`, `lock_at`는 서로 다른 의미일 수 있어 실제 데이터에서 비교해야 한다.
- **개인정보 주의:** 선택적 `postHogDistinctId`는 사용하지 않는다. 업스트림에서도 계정 환경 변수를 설정하지 않는다.

## 다음 검증

1. 인증 없이 GitHub Actions에서 두 테스트 실행 결과 확인
2. Android 소비자 앱 Gradle 빌드와 API 연동 검증(다음 PoC)
3. 사용자가 직접 로그인하는 안전한 로컬 환경에서 **학번/성명/쿠키/토큰 제외**한 학기·과목 ID 대응, 마감 필드 패턴, 수업 수량과 시간의 일치 여부만 검증
4. ssuMCP REST 운영 경로와 접근조건 별도 검증

실제 학교 계정 정보는 코드, GitHub Actions Secret, PR 댓글, 출력 로그, 공개 이슈에 저장하지 않는다.
