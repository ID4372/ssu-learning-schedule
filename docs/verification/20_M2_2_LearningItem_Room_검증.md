# M2.2 — LearningItem 식별·Subject 관계·Room 캐시 (Issue #21)

## 작업 범위와 기준

2026-11-20, `ID4372/ssu-learning-schedule`, 전용 Worktree `m2-2-learning-room`, 브랜치 `ID4372/m2-2-learning-room`에서 구현했다. 시작 시 작업 트리는 깨끗했고 `git fetch origin main` 결과의 `origin/main`과 HEAD는 모두 `16cce45`였다. 기존 전용 Worktree/브랜치를 그대로 사용하며 다른 Worktree의 파일·브랜치·미커밋 변경을 수정하지 않았다. 같은 커밋이라 별도 병합은 필요하지 않았다. 초기 샌드박스의 fast-forward 명령은 ORIG_HEAD 잠금 권한 오류로 적용되지 않았다.

최초 구현 단계에서는 Commit·Push·PR·병합·Issue 종료를 수행하지 않았다. 이후 사용자 승인에 따라 최종 검토·Commit·Push·main 대상 PR 생성까지 진행한다. 병합·Issue 종료는 수행하지 않는다. M2.4 UI·공통 내비게이션·M4 위젯은 변경하지 않는다.

검토 근거는 requirements/requirements.md, domain/도메인_모델_개발_기준본.md, architecture/아키텍처_설계.md, implementation/모듈별_구현_설계.md, implementation/코딩_표준.md 및 verification의 M1.5·M2.1 보고서다. 기존 단일 :app, 5개 기능군·17개 기능 모듈·7개 업무 모델의 책임을 유지한다. 아래 Entity·조회 상태·후보 값·캐시 계약은 기술적 보조 타입이며 새 업무 도메인이나 독립 DB가 아니다.

## 설계 결정

### 원본 식별과 저장 자격

- 학습 항목 ID는 길이 접두사를 붙인 `(lms-course, SHA-256 사용자 키, LMS termId, courseId)`와 `(namespace, 항목 원본 ID)`의 조합이다. 문자열 경계 충돌을 막고 제목·과목명·URL·순서·UUID를 식별 근거로 사용하지 않는다.
- 과제는 `assignment:assignment_id`, 영상은 `module-item:moduleItemId`를 우선하고 없으면 `component:component_id`를 사용한다. 서로 다른 namespace의 같은 숫자를 병합하지 않는다. 영상의 두 원본 ID가 같은 항목이라는 별도 alias 추론은 하지 않는다.
- 원본 항목 ID가 없으면 현재 네트워크 결과에는 표시하지만 `sourceKey=null`로 유지하고 Room에 저장하지 않는다. 전체 성공으로 표시하지 않으며, 재시작 후 복원할 영구 ID를 만들지 않는다.
- TODO와 SUBJECTS_COMPARISON은 서로 다른 원본 조회 범위다. 물리적 PK는 `(scopeKey, itemId)`이며, 논리적 항목 ID는 두 조회 경로에서 동일할 수 있다. 어느 조회가 다른 조회의 성공 데이터·시각을 덮어쓰지 않는다.
- 학습 범위는 LMS termId만으로 성립한다. 시간표 학기 매핑이 아직 없더라도 저장할 수 있도록 CacheScope의 academicYear=0, term=""를 **미매핑 기술적 표식**으로 사용한다. 학년·학기 이름을 추정하지 않으며, 시간표 학기 바인딩 이후에도 같은 LMS 학습 캐시를 복원한다. 요청의 selectionGeneration은 계속 별도로 검증한다.

### Subject와 ClassSession

기존 `subjects`·`subject_references`·`SubjectStorageCoordinator`를 사용한다. LMS 과목은 `(사용자, LMS 학기, courseId)`에서만 동일성을 판단한다. 같은 이름의 다른 LMS 강좌·분반은 별도 Subject다. 같은 LMS 강좌의 항목들은 복원 시 같은 Subject 인스턴스를 공유한다.

현재 원본에는 시간표와 LMS 강좌를 확실히 연결하는 공통 원본 식별자가 없다. 시간표 Subject와 LMS Subject는 각각 보존하고, 이름 일치나 기존 강좌 링크 후보만으로 합치지 않는다. 향후 원본으로 공유 동일성을 입증해야 기존 `retainLearningReference` 계약을 적용할 수 있다. 현재 원본에서 반복 수업 일정 연결을 확인할 수 없어 모든 ClassSession 연결은 null이며, 캐시에 외부에서 임의 연결한 항목을 넣는 것도 거부한다.

시간표 갱신은 자기 reference와 observations/sessions만 교체한다. 학습 reference는 학습 조회 범위의 전체 트랜잭션 안에서 재계산한다. FK RESTRICT와 독립 reference가 Subject를 보호한다. 시간표 실패·정상 0건이 학습 항목이나 학습 소유 Subject를 지우지 않는다. 반대로 학습 0건도 시간표·공지에 영향을 주지 않는다.

### Room v2 → v3와 갱신 정책

기존 DB 버전은 **2**였다. `learning_courses`, `learning_items`를 추가하는 `MIGRATION_2_3`을 등록하고 v3 스키마를 export한다. 기존 `MIGRATION_1_2`와 함께 등록하며 destructive fallback은 사용하지 않는다. 기존 시간표·공지 테이블이나 데이터는 마이그레이션에서 수정하지 않는다.

기존 `sync_metadata`에 조회 범위별 시도 결과를 저장한다. 공통 `SyncAttemptResult`의 SUCCESS/EMPTY/FAILED를 유지하고 PARTIAL을 추가하며, 화면의 READY 문자열을 공통 DB 성공 코드로 대신 사용하지 않는다. `learning_courses`는 조회 범위·courseId별 마지막 완전 성공 시각과 시도 정보를 갖는다. 항목은 course membership 복합 FK(CASCADE)와 Subject FK(RESTRICT)를 가진다. 메타데이터·항목·Subject·reference 변경은 하나의 Room transaction이다. REPLACE로 부모를 지우지 않고 Upsert를 사용한다.

| 원본 결과 | 항목 처리 | 성공 시각 |
|---|---|---|
| 정상 데이터 | 해당 범위의 완전한 과목 스냅샷 교체, 사라진 과목 정리 | 전체 및 성공 과목 갱신 |
| 정상 0건 | 해당 조회 범위만 비우고 EMPTY 기록 | 전체 성공 시각 갱신 |
| 전체 실패 | 기존 항목·Subject·과목 메타데이터 유지, FAILED와 오류 분류·시도 시각 기록 | 기존값 유지 |
| 부분 실패 | 완전 성공 과목만 교체; 불완전 과목은 확인된 ID의 항목만 Upsert; 누락 과목도 보존 | 성공 과목만 갱신; 전체·실패 과목 기존값 유지 |
| 저장 실패 | 트랜잭션 롤백, 기존 데이터와 성공 시각 유지, 메모리 상태 STORAGE | 성공을 게시하지 않음 |

성공 과목의 정상 0건은 실패 과목 데이터에 영향을 주지 않고 그 과목만 비운다. 동일 ID 충돌·누락·과목 메타데이터 불일치는 불완전 자료로 처리한다. 시도 시작 시각과 성공 완료 시각을 분리한다. 필터된 TODO 결과의 정상 성공은 **그 조회 범위의 성공**이며 전체 LMS 영상 수집의 증거가 아니다.

### Repository·관찰·동시성

Application의 기존 Room DB를 `RoomLearningCache`에 주입한다. Repository의 StateFlow는 선택 계정·학기·조회 경로의 캐시를 관찰하고, 재생성·학기 A→B→A에서 해당 범위를 복원한다. Room emission은 기존 쓰기 장벽 안에서 다시 읽어 오래된 emission이 최신 결과나 로그아웃 삭제를 덮어쓰지 않게 한다. 현재 요청의 저장 emission으로 ID 없는 현재 표시 항목을 지우지 않는다. 기존 API 전용 단위 테스트용으로 cache 생략 경로는 유지하지만, 제품 Application은 항상 Room 어댑터를 사용한다.

네트워크·CPU 매핑은 장벽 밖에서 수행하고 기존 `SemesterRepository.commitIfCurrent` 안에서만 저장한다. 세션 세대·선택 학기 세대·요청 scope/순번을 함께 검사한다. 동일 경로 진행 중 요청은 합치며 다른 경로의 새 요청은 이전 응답을 무효화한다. 취소·타임아웃·로그아웃·학기 전환 후 큐에 남은 요청의 network guard도 닫는다.

로그아웃이 저장 도중 시작되면 인증은 즉시 무효화되고, 삭제는 같은 쓰기 장벽 뒤에서 실행된다. 항목/과목 membership → 시간표 observations → references → Subject → 개인 metadata 순으로 삭제한다. 공지 데이터는 유지한다. 삭제 실패 시 기존 인증 Repository가 새 로그인을 차단한다. 삭제 완료 후 늦은 이전 응답은 저장을 시작할 수 없다.

## 변경 파일

- core/database: `AppDatabase.kt`, `CacheEntities.kt`, `SubjectStorageCoordinator.kt`, 신규 `LearningEntities.kt`, `LearningDao.kt`, `LearningMigration.kt`.
- 학습 Data: 신규 `data/cache/LearningCache.kt`, `RoomLearningCache.kt`; 기존 `LearningMapper.kt`, `LearningRepositoryImpl.kt` 확장.
- 공통 동기화: `core/sync/CacheScope.kt`의 SyncAttemptResult에 PARTIAL 추가. 기존 상태 코드는 유지.
- 학습 Domain 계약: `LearningRepository.kt`에 원본 마감 후보, 저장 오류, 전체·과목별 성공 시각 추가. 7개 업무 모델 파일은 변경하지 않는다.
- 앱 조립: `SsuScheduleApplication.kt`의 마이그레이션·캐시 주입.
- 스키마: `app/schemas/kr.ac.ssu.learningschedule.core.database.AppDatabase/3.json`.
- 테스트: 신규 `LearningCacheConcurrencyTest.kt`, `RoomLearningCacheTest.kt`; 기존 `RoomNoticeCacheTest.kt`의 재오픈 migration chain에 2→3 등록.
- 문서: 이 보고서.

## 검증

최종 실행 결과는 아래에 기록한다. 최초 샌드박스 실행은 wrapper 다운로드/SDK 접근 제한으로 진행되지 않았고, 확장 권한으로 재실행했다. 시스템 전역 Java·SDK·Gradle 설정은 바꾸지 않았다. 빌드 로그·임시 스크립트·APK 보관본은 Git 제외 `.local/`에만 둔다.

```powershell
$env:JAVA_HOME='C:/Program Files/Unity/Hub/Editor/6000.3.21f1/Editor/Data/PlaybackEngines/AndroidPlayer/OpenJDK'
$env:ANDROID_HOME='C:/Users/SAMSUNG/AppData/Local/Android/Sdk'
.\gradlew.bat --no-daemon '-Pkotlin.compiler.execution.strategy=in-process' :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug --max-workers=1 --console=plain
.\gradlew.bat --no-daemon '-Pkotlin.compiler.execution.strategy=in-process' -I .local/m22-isolation.gradle :app:assembleDebug :app:assembleDebugAndroidTest --max-workers=1 --console=plain
```

격리 init script는 `:app`의 applicationId/testApplicationId를 각각 `kr.ac.ssu.learningschedule.m22`, `kr.ac.ssu.learningschedule.m22.test`로만 바꾼다. 제품 Gradle 파일은 변경하지 않는다. 에뮬레이터는 API 36의 읽기 전용 AVD, 5584/5585 포트·전용 adb 서버 5042를 사용한다. 기존 AVD의 사용자 데이터를 초기화하거나 다른 Worktree의 프로세스·기기를 종료하지 않는다.

| 최초 구현 검증 | 결과·근거 |
|---|---|
| JVM 전체 | **204개 통과**, 실패 0·오류 0·skip 0. `app/build/test-results/testDebugUnitTest/TEST-*.xml` 합산 |
| 학습 JVM | 기존 API/Mapper 21개 + 신규 캐시 동시성 9개. 실제 AuthRepositoryImpl/SemesterRepositoryImpl의 장벽을 사용한 계정 A→로그아웃→B, 삭제 실패의 로그인 차단, 저장 중 로그아웃, 학기 A→B→A, Repository 재생성 복원, 동시 요청 합치기/응답 역전, 저장·관찰 읽기 실패와 복구 검증 |
| Android 계측 | **28개 통과**, assertion 실패 0. 신규 RoomLearningCacheTest **10개**, 기존 RoomTimetableCacheTest **9개**, RoomNoticeCacheTest **9개**. runner `OK (28 tests)`, 5.305초, `INSTRUMENTATION_CODE: -1` |
| Room 학습 관계·캐시 | namespace/강좌별 중복 방지, 공유 Subject 인스턴스, 누락 ID 비영속화, 미검증 ClassSession 거부, 부분 실패/과목별 정상 0건과 성공 완료 시각, 사용자·학기·조회 경로 격리, FK 거부, 중복 입력 거부, SQL trigger 실패 전체 롤백, 프로세스 DB 재오픈 복원 |
| 마이그레이션·회귀 | MigrationTestHelper로 실제 v2→v3 export schema 엄격 검증. 시간표 Subject/reference/observation/session/성공 metadata와 공지/category/membership/성공 metadata 보존. 기존 v1→v2 테스트 후 Room 재오픈의 v2→v3 체인도 통과. `PRAGMA foreign_key_check` 0건 |
| Debug APK | 일반 APK 생성 성공. `aapt2 dump badging`에서 `kr.ac.ssu.learningschedule` 확인. 최신 일반 APK는 `.local/m22-standard-debug.apk`에 보관 |
| 격리 계측 APK | `.m22` 앱 및 `.m22.test` 테스트 APK 생성·설치 성공. 최초 검증 시 `app/build/outputs/apk/`는 계측 격리 빌드였음 |
| Lint | **오류 0·경고 35**, 기존 M2.1 기록과 동일한 경고 수. 수정한 Learning/SubjectStorageCoordinator/AppDatabase/CacheScope 위치 경고 0. 억제·baseline·의존성 업그레이드 없음 |
| 변경 검토 | `git diff --check` 통과. 변경 파일 UTF-8/LF 확인. 기존 7개 업무 모델·UI·Navigation·Gradle 의존성 설정 미변경. 최초 로컬 검증 시점의 HEAD는 `16cce45`, 당시 변경은 미커밋 상태 |

일반 최종 품질 실행은 `.local/quality-final.log`의 **BUILD SUCCESSFUL (3분 53초)**, 격리 최종 빌드는 `.local/isolated-final.log`의 **BUILD SUCCESSFUL (1분 29초)**를 확인했다. JVM/XML과 Lint XML/HTML은 app/build 아래, Android runner/설치 전후 exit-info는 `.local/room-instrumentation.log`, `.local/android-exit-before.log`, `.local/android-exit-after.log`에 있다. 진단용 로그는 원격 저장소에 포함하지 않는다.

초기 fixture의 Kotlin 타입 추론 오류와 PowerShell의 점 포함 Gradle 옵션 분리 오류는 명시적 타입 및 인용으로 수정했다. 로컬 .ps1 실행 정책 차단 후에는 시스템 정책을 바꾸지 않고 동일한 native 명령을 직접 실행했다. 이를 테스트 통과로 세지 않았으며, 위 표는 수정 후 최종 결과다. 기존 Gradle/Kotlin deprecation 및 D8 Kotlin metadata 호환 경고는 남아 있다. APK 빌드·실제 계측 성공을 확인했지만 경고를 해결했다고 주장하지 않는다.

Android 재현 명령:

```powershell
# .m22 전용 APK 두 개를 같은 읽기 전용 guest에 설치한 뒤 실행
adb -P 5042 -s emulator-5584 install -r app/build/outputs/apk/debug/app-debug.apk
adb -P 5042 -s emulator-5584 install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -P 5042 -s emulator-5584 shell am instrument -w -r -e class 'kr.ac.ssu.learningschedule.feature.learning.RoomLearningCacheTest,kr.ac.ssu.learningschedule.core.database.RoomTimetableCacheTest,kr.ac.ssu.learningschedule.feature.notice.RoomNoticeCacheTest' kr.ac.ssu.learningschedule.m22.test/androidx.test.runner.AndroidJUnitRunner
```

첫 전용 guest는 offline/연결 불안정과 호스트 여유 메모리 약 400MB를 관찰한 뒤 종료했으며, 그 guest에서 테스트는 시작하지 못했다. 원인을 특정 앱 결함으로 확정하지 않는다. 이번 작업의 빌드 프로세스만 정리한 뒤 SDK 기본 emulator로 다시 시작했다. API 36이 요청 RAM 1536MB를 실제 3072MB로 올리는 로그를 확인했다. 다른 Worktree의 emulator·Java 프로세스는 종료하지 않았다.

재시작한 guest의 부팅 완료 후 설치했다. 부하 회복 구간에서 CPU idle 96.2%/95.4%/94.5%, 호스트 여유 약 3GB를 관찰했으나, 이후 최종 빌드와 APK 재설치를 거친 **실제 계측 직전 loadavg는 7.58/6.34/8.01**이었다. M2.1 보고서의 반복 실행 안정 조건을 모두 충족한 실험은 아니다. 이번 기록은 이 환경에서 최종 Room 테스트 28개를 한 번 실행한 결과이며, 안정 조건 반복/재부팅 스트레스 실험을 통과했다고 주장하지 않는다.

최종 실행 전 exit-info는 비어 있었고, 실행 후에는 instrumentation 종료에 따른 `USER REQUESTED/FORCE STOP` 1건만 확인했다. 이 실행의 새 ANR·crash 기록은 없었다. 이전 M2.1의 부팅/자원 경합 ANR을 해결했다는 뜻은 아니다. 테스트가 끝난 뒤 이번 작업의 전용 guest와 ADB 서버를 종료했다.


## PR 전 최종 자체 검토

사용자의 후속 승인에 따라 2026-11-20에 최신 origin/main을 다시 fetch했다. 기준은 여전히 `16cce45`이며 선행 M2.1·M3.4를 포함한다. main-integration-verify의 별도 Back 안정화 브랜치와 그 작업 파일은 수정하지 않았다. origin/main 대비 변경 파일 18개 전체를 검토했다.

- v2/v3 export JSON의 기존 테이블 정의는 모두 동일하며 추가 테이블은 learning_courses/learning_items 두 개다. 비파괴 migration, FK, reference 소유권, 사용자·학기·강좌·항목 namespace, commitIfCurrent의 세션/학기/요청 순번 및 로그아웃 삭제 장벽을 재확인했다.
- 새로고침 진입 시 캐시 읽기 실패가 기존 성공 시각을 메모리 상태에서 누락시키던 경로를 수정했다. 현재 문맥을 다시 검사하고 기존 entries/succeededAt/attemptedAt/courseSucceededAt를 유지한다. 읽기 실패가 새 원본 조회나 Room 쓰기로 진행되지 않고 재시도 가능한지 회귀 테스트 1개를 추가했다.
- 최종 JVM **205개 통과**, 실패·오류·skip 0. 최초 204개에 회귀 1개를 더한 결과이며 학습 캐시 동시성 테스트는 총 10개다.
- Debug 앱·Android 테스트 APK 빌드와 Lint 재실행 성공: `.local/pr-final-quality.log`, **BUILD SUCCESSFUL (5분 21초)**. Lint 오류 0·기존 경고 35개. 최신 일반 APK를 `.local/m22-standard-debug.apk`에 보관했으며 현재 app/build APK 출력도 일반 패키지다.
- Android Room **28개 통과** 원본 runner 기록과 종료 코드를 재확인했다. 후속 수정은 Repository의 캐시 읽기 실패 표시 경로·JVM 테스트·주석에 한정되며, 기존 28개 검증 이후 Entity/DAO/캐시 어댑터/migration/Android 테스트 소스는 바뀌지 않았다. 이 단계에서 기기 계측을 재실행한 것은 아니다.
- UI·Navigation·Back 테스트·7개 업무 모델·CI workflow·의존성 설정 변경은 없다. M2.3 마감 의미 해석은 구현하지 않았고 원문 후보만 보존한다.
- Stage 후보 18개에 .local/build/APK/로컬 로그/환경 설정/키 파일이 없음을 확인했다. 토큰·개인키 패턴 검사 및 파일 내용 검토에서 실제 계정·쿠키·개인 원본 응답은 발견하지 않았다. 모든 변경 텍스트는 UTF-8/LF이며 git diff --check를 통과했다.

PR은 main 대상으로 만들고 `Refs #21`, 상위 `Refs #4`로 연결한다. 원격 CI는 로컬 Android 기기 테스트를 대체하지 않는다. CI 최종 결과는 PR 본문과 checks에 기록하며, PR 병합·Issue 종료는 하지 않는다.

## 데이터 정합성 위험과 미검증

- 실계정 로그인·실제 LMS 원본 조회·공식 LMS와 비교를 수행하지 않았다. courseId·assignmentId·moduleItemId·componentId의 운영 안정성과 분반 대응은 **미검증**이다. 원본 API 전체 영상 수집 범위도 기존과 같이 미검증이다.
- 원본 ID가 없는 항목은 재시작 시 복원되지 않는다. 이 한계를 숨기기 위한 제목 기반 합성 영구 ID는 만들지 않는다.
- 부분 실패 시 과거 항목이 오래 남을 수 있다. 불완전 응답을 정상 삭제 증거로 삼지 않는 보존 정책이며, 성공 과목·전체 조회 시각을 구분한다.
- 시간표와 LMS의 실제 공유 Subject 관계·반복 ClassSession 연결은 원본 증거가 없어 **미검증/미연결**이다. 동일 이름의 별도 Subject는 의도한 결과다.
- 사용자 키 SHA-256은 DB 범위 식별용이며 암호화 수단이 아니다. 개인 캐시는 기존 앱 전용 DB에 저장되고 로그아웃 시 삭제된다. 비밀번호·쿠키·토큰·실제 개인 응답은 이 작업에서 기록하지 않는다.
- 부팅/자원 경합에 따른 Android 계측 시작 ANR 위험은 M2.1 이력이 있으며, 이번 결과로 일반적 해결을 주장하지 않는다.
- 원격 CI 결과는 후속 PR checks에서 확인한다. 실제 기기·프로세스 강제 종료 중 디스크 정리·서버 파서 동작은 별도 검증 범위다. APK 빌드만으로 계측 통과나 실제 원본 정합성을 주장하지 않는다.

## M2.3 인계

`LearningItem.dueAt`는 계속 null이다. `LearningEntry.deadlines`와 Room 항목에 `due_date`, `due_at`, `submission_deadline`, `late_at`, `lock_at` 원문 후보를 별도 보존했다. 이 값의 의미·우선순위·시간대·마감 경계·영상 구간을 임의 확정하지 않았다. M2.3은 실제 원본과 대조한 뒤 변환·분류·정렬을 구현해야 한다.

캐시에서 복원한 후보와 새 원본 후보는 같은 기술적 계약을 사용한다. 전체 성공 시각이 모든 과목의 현재 성공을 뜻하지 않을 수 있으므로 부분 실패 상태와 `courseSucceededAt`를 함께 해석해야 한다. TODO/비교 범위를 합칠 경우에는 두 경로가 같은 항목/전체 모집단이라는 추가 원본 검증과 병합 정책이 먼저 필요하다.
