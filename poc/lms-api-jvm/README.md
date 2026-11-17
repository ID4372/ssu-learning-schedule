# LMS-API PoC — 인증 없는 JVM 검증

## 목적

우리 Android 프로젝트에 LMS-API를 적용하기 전에 **공개 배포물의 의존성 해결, 공개 API 시그니처, 필수 데이터 모델**을 검증한다. **실제 숭실대학교 로그인이나 서버 응답의 정상 동작을 증명하는 테스트가 아니다.**

- 의존성: `io.github.chlwhdtn03:lms:1.6.13` (공식 README 기준)
- Kotlin JVM: `2.4.0`, Java 실행·컴파일 기준: **JDK 21 이상**, Gradle: `9.5.0` (Windows CMD 검증: JDK 21·23; 앱 프로젝트 전체의 버전 확정이 아님)
- 컴파일 시 공개 API: `loginLMS`, `getTerms`, `getTodoList`, `getTimetable`
- 합성 데이터: `TodoList`의 유형·마감일·링크·식별자, `TimetableCell`의 요일·시간·강의실
- 실제 계정·비밀번호·토큰·쿠키가 필요한 테스트 **없음**
- 테스트 중 학교 서버·외부 분석 서비스 **요청 없음**

## 재현 방법

JDK 21 이상, Gradle 9.5.0을 설치한 환경:

```bash
cd poc/lms-api-jvm
gradle test --no-daemon
```

[GitHub Actions](../../.github/workflows/lms-api-poc.yml)은 이 소비자 테스트와 함께 공개 LMS-API 저장소의 `./gradlew :library:jvmTest`도 실행하도록 구성한다. 업스트림 저장소는 재현 가능하도록 특정 커밋에 고정한다. 별도 자격 증명은 전달하지 않는다.

**JDK 17·20은 지원하지 않는다.** LMS-API 1.6.13의 JVM 배포물은 Java 21 바이트코드(major 65)를 포함한다. 소비자 코드의 JVM 타깃만 낮춰서는 실행할 수 없다. `JAVA_HOME`을 지정한 경우 CMD·PowerShell 스크립트는 해당 경로의 Java 실행 파일과 컴파일러가 모두 21 이상인지 검사하고, 호환되지 않으면 다른 JDK로 조용히 전환하지 않고 실패한다. `JAVA_HOME`이 없을 때만 설치 경로를 검색한다. [실패 원인·배포물 조사·검증 결과](./JDK_COMPATIBILITY.md)를 참고한다.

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


## 실계정 검증 — 본인 Windows PC에서만 수행

> 이 단계는 **사용자 본인 인증이 필요한 별도 로컬 작업**이다. GitHub Actions에서는 비밀번호나 실제 학교 계정으로 로그인하지 않는다. 실행 전 공개 라이브러리 `chlwhdtn03/LMS-API`가 개인 개발자의 비공식 소프트웨어임을 이해하고 사용 여부를 판단한다.

1. GitHub에서 [LMS API PoC workflow](../../.github/workflows/lms-api-poc.yml)의 **성공한 최신 실행**을 열고 **Artifacts → `ssu-lms-account-poc-windows`** ZIP을 다운로드한다. Actions는 코드와 라이브러리만 묶으며 자격 증명을 포함하지 않는다.
2. ZIP을 압축 해제한다. 폴더 안에 `start.cmd`, `bin/`, `lib/`가 있어야 한다. 실계정이 저장된 파일을 만들지 않는다.
3. Windows PowerShell에서 압축을 푼 폴더로 이동하고 `./start.cmd` 또는 `.\start.cmd`를 실행한다. JDK 21 이상이 필요하며 Android Studio의 JBR도 실제 버전을 확인한다. 오래된 JDK를 가리키는 `JAVA_HOME`은 먼저 수정한다.
4. **자기 자신의** LMS ID와 비밀번호를 콘솔에서 직접 입력한다. 비밀번호는 화면에 표시되지 않는다. 절대로 ChatGPT·GitHub·메신저·스크린샷으로 전송하지 않는다.
5. 출력되는 학기 목록에서 현재 시험하려는 학기를 선택한 뒤 U-Saint 시간표 조회 학년도(기본 2026), 학기(기본 2)를 지정한다. 실제 학교 계정으로 **로그인 → 학기 → 할 일 목록 → 시간표**를 조회하고 로그아웃을 요청한다.
6. 결과 중 `=== SHAREABLE_AGGREGATE_RESULT_BEGIN ===`과 `=== SHAREABLE_AGGREGATE_RESULT_END ===` **사이의 내용만** 복사해 검토한다. 예상치 못한 오류 로그, 학번, 과목명, 원본 JSON, 쿠키, 토큰, LMS URL, 비밀번호는 공유하지 않는다.

### 확인되는 항목과 한계

- 로그인과 학기 조회 성공 여부
- LMS 과목 수, 수강 과목 권한 오류 수, 과제·동영상 항목 수
- `due_date`, `submission_deadline` 값 존재 건수 및 서로 다른 건수
- 과제 원문 URL·항목 식별자 존재 건수
- 시간표의 수업 건수와 **과목명 기반 매칭 후보** 분포 (실제 LMS 과목 ID 동일성까지 입증하지 못함)
- 원본 학교 사이트의 시간표·마감일과 데이터 일치 여부는 사용자가 직접 비교해야 한다.
- 앱 기능/실기기 위젯/계정 전환 경합 테스트는 포함하지 않는다.

**보안 유의:** 로컬 프로그램 자체는 원본 학사 데이터를 저장하거나 출력하지 않지만, 비공식 LMS-API 라이브러리는 인증을 위해 학교 시스템과 통신하며 프로세스 메모리에 세션·인증 값을 유지할 수 있다. 기본적인 신뢰·학교 규정 확인은 필요하다. 타인 계정을 사용하거나 우회 인증을 시도하지 않는다. 인증 실패 또는 timeout 시 응답·오류 전문을 공유하지 않는다.

### 개발자가 로컬로 직접 패키징할 경우

JDK 21 이상 및 Gradle 9.5.0이 있다면:

```powershell
cd poc/lms-api-jvm
gradle test installDist --no-daemon
.\build\install\ssu-lms-account-poc\start.cmd
```

**CI 성공은 실계정 로그인 성공의 증거가 아니다.** CI는 프로그램의 컴파일과 합성 입력 계약만 검사한다.

## ZIP 다운로드가 Chrome에 의해 차단되는 경우: 소스에서 직접 실행

Chrome/Windows 보안 기능을 끄거나 파일 차단을 우회하지 않는다. 이미 설치된 **Git**과 **JDK 21 이상**을 활용해 GitHub에서 코드를 가져온 다음 **검토 가능한 로컬 스크립트**로 실행할 수 있다. `gradle` 명령을 전역 설치할 필요는 없다.

PowerShell에서:

```powershell
cd "$env:USERPROFILE\Desktop"
git clone --branch poc/lms-api-verification-20261115 --single-branch https://github.com/ID4372/ssu-learning-schedule.git
cd .\ssu-learning-schedule\poc\lms-api-jvm
.\setup-and-run.cmd
```

이미 같은 저장소 폴더가 있다면 재차 clone하지 말고 해당 저장소에서 `git fetch` 후 PoC 브랜치를 체크아웃한다. 다른 프로젝트의 미커밋 변경 사항이 있다면 먼저 보호한다.

이 스크립트가 하는 일:

1. `JAVA_HOME`을 우선 검증하고, 미지정 시 Android Studio 설치 폴더 등에서 **JDK 21 이상**을 찾는다. 실행 파일·컴파일러가 없거나 호환되지 않으면 중단한다.
2. Windows 사용자의 `%LOCALAPPDATA%\SSULmsPoc` 폴더에 **Gradle 9.5.0 공식 바이너리 ZIP**을 내려받는다.
3. [Gradle 공식 SHA-256](https://gradle.org/release-checksums/) `553c78f50dafcd54d65b9a444649057857469edf836431389695608536d6b746`와 일치하는지 검증하며, 불일치하면 실행을 거부한다.
4. Gradle을 **사용자 프로필 내부에만 압축 해제**한다. 관리자 권한, Windows PATH 영구 수정, PowerShell 실행 정책 변경을 하지 않는다.
5. 로컬 프로젝트에서 `test installDist --no-daemon`을 실행해 라이브러리 의존성을 받아 검증 프로그램을 컴파일한다.
6. 빌드 성공 시 로컬 검증 프로그램을 실행한다. 계정은 화면에서 직접 입력하며 **원본 학사 데이터나 인증 값은 GitHub/CI로 전송하지 않는다**. 단, 비공식 LMS-API가 학교 서비스에 로그인하기 위해 네트워크를 사용하는 점은 동일하다.

계정 검증을 시작하지 않고 **컴파일만** 하려면 `powershell -NoProfile -File .\setup-and-run.ps1 -BuildOnly`를 사용한다. PowerShell이 실행 정책 때문에 스크립트를 막는다면 정책을 임의로 우회하지 말고 표시된 오류를 확인한다.

### 이 방법의 제한

소스로 직접 빌드해도 외부 라이브러리 또는 코드의 안전성이 자동 보장되는 것은 아니다. Chrome의 차단 사유가 소스 코드만으로 해소되는 것도 아니다. 사용자는 실행 전 파일을 검토할 수 있으며, 학교 계정으로 로그인하는 단계는 사용자 본인의 선택이다.

## Windows에서 `running scripts is disabled`가 발생한 경우

PowerShell 실행 정책을 바꿀 필요가 없다. **`setup-and-run.cmd`는 이제 독립된 Windows 배치 파일로 동작**하며 `.ps1`을 실행하지 않는다. Git이 이미 체크아웃한 기존 프로젝트에서 다음처럼 최신 브랜치를 받은 뒤 실행한다.

```powershell
cd "$env:USERPROFILE\Desktop\ssu-lms-poc-check"
git pull --ff-only
cd .\poc\lms-api-jvm
.\setup-and-run.cmd
```

이 배치 파일은 명시적으로 고정한 Gradle 9.5.0 바이너리를 공식 주소에서 `curl.exe`로 내려받고, `certutil.exe`로 [공식 SHA-256](https://gradle.org/release-checksums/)과 대조해 일치하는 경우에만 Windows 기본 `tar.exe`로 압축을 푼다. JDK 21 이상을 검증한 뒤 프로그램을 **로컬에서 빌드**한다. 모든 작업은 사용자 폴더 안에서 수행되고 관리자 권한, 시스템 PATH 변경, PowerShell 정책 변경은 없다.

테스트만 할 때는 `setup-and-run.cmd --build-only`를 사용한다. 여전히 GitHub에 자격증명을 업로드하거나 강제로 파일 차단을 해제하지 않는다. CMD 파일도 실행 전에 소스를 검토하고, PC의 보안 도구가 별도로 차단한다면 메시지를 확인한 후 중단한다.
