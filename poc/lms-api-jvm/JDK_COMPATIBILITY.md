# LMS-API 1.6.13 JVM PoC — JDK 호환성 검증

확인일: 2026-11-16. 대상: [PR #1](https://github.com/ID4372/ssu-learning-schedule/pull/1), `poc/lms-api-verification-20261115`, 수정 전 HEAD `ef54c184b4770560418a091ee536854e74a79817`.

## 실패와 전체 원인

[Actions 실행 43728885874](https://github.com/ID4372/ssu-learning-schedule/actions/runs/43728885874)의 [Windows JDK 17 job 132858172424](https://github.com/ID4372/ssu-learning-schedule/actions/runs/43728885874/job/132858172424) 로그를 확인했다. Temurin 17.0.21에서 컴파일은 성공했으나 `LmsApiContractTest`의 테스트 3개가 `UnsupportedClassVersionError`로 실패했다. 기존 스크립트는 이 JDK를 `Using Java 17+ JDK`로 수락했다. Gradle 실패 뒤 종료 코드 1을 반환한 기존 동작은 유지한다.

CI 콘솔은 테스트 예외를 축약해서 클래스 이름·버전 상세를 출력하지 않았다. 수정 전 HEAD의 빌드 설정·테스트를 별도 로컬 임시 프로젝트에 복사하여 OpenJDK 17.0.18에서 `gradle test --offline --no-daemon`으로 재현했다. 학교 인증·네트워크 호출을 수행하지 않는 동일한 계약 테스트다. XML 테스트 보고서에서 확인한 상세는 다음과 같다.

| 테스트 | 실패 시 로드한 클래스 | 바이트코드 / 실행 JVM 지원 상한 |
|---|---|---|
| `timetableModelExposesScheduleWithoutLmsSubjectId` (68행) | `io/github/chlwhdtn03/data/Lms/TimetableCell` | 65.0 / 61.0 |
| `todoModelExposesTypeDeadlineLinkAndIdentifiers` (48행) | `io/github/chlwhdtn03/data/Lms/TodoList` | 65.0 / 61.0 |
| `publicApiCallbacksCanBeReferencedWithoutCallingNetwork` (32행) | `io/github/chlwhdtn03/LmsApi` | 65.0 / 61.0 |

각 예외는 해당 클래스가 더 최신 Java Runtime으로 컴파일되었으며 현재 Runtime은 class file version 61.0까지만 지원한다고 명시했다. 이는 테스트의 네트워크 동작이나 계정 입력 문제로 발생한 오류가 아니다.

## 배포물의 실제 실행 요구사항

- Maven 좌표: `io.github.chlwhdtn03:lms:1.6.13`이 선택하는 [JVM 배포물 `lms-jvm:1.6.13`](https://repo.maven.apache.org/maven2/io/github/chlwhdtn03/lms-jvm/1.6.13/).
- 검사한 JAR: `library-jvm-1.6.13.jar` (Gradle 캐시 이름; 배포 URL 파일명은 `lms-jvm-1.6.13.jar`). SHA-256: `2183133e9f1ce08063ae748b90e1ffcf0c4d97a0da897fdb990be2e81924436a`. 로컬 파일 해시가 배포 메타데이터의 값과 일치한다.
- `javap -verbose`로 위 세 클래스의 major 65, minor 0을 확인했다. JAR의 모든 `.class` 헤더를 별도로 읽어 총 439개가 major 65임도 확인했다.
- [JVM 명세 Table 4.1-A](https://docs.oracle.com/javase/specs/jvms/se21/html/jvms-4.html#jvms-4.1-200-B)는 major 61을 Java 17, major 65를 Java 21로 정의한다. 따라서 **이 JVM 배포물의 실행 기준은 Java 21 이상**이다.
- [배포 Gradle 메타데이터](https://repo.maven.apache.org/maven2/io/github/chlwhdtn03/lms-jvm/1.6.13/lms-jvm-1.6.13.module)의 JVM variant에는 `org.gradle.jvm.version` 속성이 없다. 호환성 검사가 의존성 선택 단계에서 차단하지 못하고 실제 클래스 로드 시 실패한 결과와 부합한다.
- [CI에 고정된 업스트림 소스](https://github.com/chlwhdtn03/LMS-API/blob/3e8b98685322ba03fc5c32693e8745cef8af6ff9/library/build.gradle.kts)는 `jvm()`과 별도 `androidLibrary`를 정의한다. Android의 JVM 11 설정을 JVM JAR의 실행 기준으로 해석하지 않는다. 공개 소스의 빌드 환경 추정보다 배포된 클래스 바이트를 실행 기준의 직접 근거로 삼았다.

기존 소비자 `jvmTarget`·`JavaCompile.options.release`의 17은 소비자 클래스의 생성 형식만 정한다. 이미 배포된 의존성의 major 65를 낮추지 않는다. 이번 변경은 JVM PoC 기준이며 Android 최소 API나 앱 전체의 기술 버전을 변경하지 않는다.

## 수정 사항

- [CI](../../.github/workflows/lms-api-poc.yml): Windows 정상 실행 매트릭스를 JDK 21·23으로 변경. Linux JDK 21 테스트 유지. 별도 JDK 17 job은 종료 코드 1, 요구 버전 안내, 빌드 미시작·성공 메시지 부재를 검사한다.
- [CMD bootstrap](./setup-and-run.cmd): `java.exe`와 `javac.exe` 모두 존재·실행·버전을 검사한다. 21 미만·잘못된 버전 출력을 거부한다. 명시된 `JAVA_HOME`이 부적합하면 다른 설치로 넘어가지 않는다. 자동 검색에서는 첫 적합 JDK를 유지하며 안내·오류 메시지를 21 이상으로 통일했다.
- [PowerShell bootstrap](./setup-and-run.ps1): 기존의 정확히 21만 수락하던 검사를 21 이상으로 조정하고 실행 JVM도 검사한다. 명시된 `JAVA_HOME` 우선 검증 정책을 일치시켰다.
- [Gradle](./build.gradle.kts): 실행 JDK 21 이상을 사전 검사하고 Kotlin/Java 타깃을 21로 맞췄다. 계정 없는 계약 테스트의 예외 상세가 향후 콘솔에 나오도록 `TestExceptionFormat.FULL`을 설정했다.
- [README](./README.md): 지원 기준·실행 안내 및 이 검증 기록을 연결했다. 인증 runner·계약 테스트·계정 및 데이터 처리 로직은 변경하지 않았다.

## 실행 결과와 미검증 범위

아래 로컬 테스트는 Windows CMD, Gradle 9.5.0에서 실행했다. 비밀번호·계정·쿠키·토큰을 제공하거나 학교 서버 요청을 실행하지 않았다.

| 검사 | 실제 결과 |
|---|---|
| 수정 전 HEAD, OpenJDK 17.0.18, `gradle test --offline --no-daemon` | 기존 3개 테스트 모두 실패 재현. XML에서 세 클래스와 65.0/61.0 불일치 확인. |
| 수정본, Temurin 21.0.7, CMD `setup-and-run.cmd --build-only` | 종료 0, `test installDist` 성공. 기존 계약 테스트 3개 통과. |
| 수정본, Oracle JDK 23.0.1, CMD `setup-and-run.cmd --build-only` | 종료 0, `test installDist` 성공. 기존 계약 테스트 3개 통과. |
| 수정본, OpenJDK 17.0.18을 `JAVA_HOME`으로 지정 | 종료 1, 지원 버전 오류 안내. 빌드 시작·다른 JDK 선택·성공 메시지 없음. |
| PowerShell 사전 검사 함수 | 21·23 수락, 17 거부. 스크립트 구문 파싱 오류 0건. 전체 PowerShell 빌드·인증 runner는 실행하지 않음. |

JDK 21·23 테스트는 각기 새 영문 임시 폴더에 소스를 복사하여 실행했고, `:test`가 실제 실행됨을 확인했다. 복사본의 빌드 설정·bootstrap·소스 파일 해시를 작업 트리와 대조해 불일치 0건을 확인했다. 원래 한글 작업 경로에서는 JDK 21의 테스트 worker가 `poc.LmsApiContractTest`를 찾지 못해 먼저 실패했다. 영문 경로에서는 동일 소스가 통과했으며, **한글 경로 문제의 정확한 원인·해결은 미검증**으로 남긴다.

`git diff --check` 통과, 문서 상대 링크 오류 0건, `src` 변경 없음도 확인했다. 테스트용 작업 트리의 생성된 `build`·`.gradle` 폴더만 정리했고 임시 경로의 XML 테스트 보고서는 유지했다.

수정 후 GitHub Actions 원격 실행은 커밋·Push 전이므로 미실행이다. 기존 [JDK 23 job](https://github.com/ID4372/ssu-learning-schedule/actions/runs/43728885874/job/132858172461)과 [Linux JDK 21 job](https://github.com/ID4372/ssu-learning-schedule/actions/runs/43728885874/job/132858172321)의 성공은 과거 근거이며 이번 수정의 원격 통과로 보고하지 않는다. JDK 20·그 밖의 모든 21 이상 버전, Android 동작 및 실계정 연동은 이번에 검증하지 않았다.

사용자 검토 전 커밋·Push·PR 생성·병합을 수행하지 않는다. 이전 문서 작업은 원래 작업 트리에 보존하고, 이번 변경은 `.worktrees/lms-ci`의 대상 PoC 브랜치에서만 진행했다.
