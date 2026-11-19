# M1.5 — Room 캐시·공유 Subject 저장·동기화 검증

검증일: 2026-11-19. [Issue #17](https://github.com/ID4372/ssu-learning-schedule/issues/17), 상위 #3.

## 1. 기준과 구현 범위

- Worktree `m1-5-room-cache-sync`, 브랜치 `ID4372/m1-5-room-cache-sync`를 재사용했다. 시작 시 변경 파일이 없었으며 HEAD와 로컬 `origin/main`은 지정된 `99d7ad73b95e6dd5c53d47b6d795440df1d684bf`였다.
- Issue #17, 요구사항, 아키텍처, 모듈 04·05와 통합 정책 1~6, 도메인 기준본, M1.2~M1.4 검증 문서, S03, 기존 Repository·DataStore·Gateway를 검토했다.
- 기존 5개 서브시스템·17개 모듈·7개 업무 도메인 모델을 유지했다. Entity, 캐시 범위, 시도 결과, 원본 관찰 필드는 기술 타입이다.
- 실제 시간표 Repository와 S03 읽기 전용 목록을 Room에 연결했다. M2 원본 조회·학습 항목 저장, 통합 동기화 서비스, 위젯, WorkManager, 서버, CI 확장은 구현하지 않았다.
- 다른 Worktree와 main의 파일을 변경하지 않았다. Commit·Push·PR 생성·병합·Issue 수정은 수행하지 않았다.

## 2. Room 및 빌드 호환성

| 항목 | 적용 |
|---|---|
| Room | runtime / ktx / compiler / testing 모두 **2.8.4** |
| Compiler | **KSP 2.3.11**, KSP2 기본 경로 |
| 기존 스택 | Kotlin **2.4.0**, AGP **8.11.1**, Gradle **8.13**, JDK **17**, minSdk **24** 유지 |
| 실행 JDK | 로컬 Temurin **17.0.18+8** |
| 스키마 | DB version 1, `app/schemas/kr.ac.ssu.learningschedule.core.database.AppDatabase/1.json` 내보내기 |

[Room 공식 릴리스 문서](https://developer.android.com/jetpack/androidx/releases/room)의 KSP 구성과 [KSP 2.3.11](https://github.com/google/ksp/releases/tag/2.3.11)을 검토했다. [KSP 2.3.12](https://github.com/google/ksp/releases/tag/2.3.12)부터 최소 AGP 8.12.0을 요구하므로 최신 KSP를 무조건 적용하지 않았다. Room 2.8.4와 KSP 2.3.11의 적합성은 이 프로젝트에서 실제 코드 생성·컴파일·패키징·계측 실행으로 확인한다. 기존 Kotlin/AGP/Gradle을 변경하거나 KAPT를 추가하지 않았다.

Room DAO와 `withTransaction`만으로 저장한다. 직접 SQLite 접근을 통한 별도 저장 경로, 파괴적 마이그레이션 fallback, 메인 스레드 쿼리 허용은 없다. 최초 Room 도입이므로 구 Room 버전에서의 마이그레이션 테스트는 없으며 이후 스키마 변경에는 버전 증가와 마이그레이션이 필요하다. API 24 실제 기기 실행은 별도 미검증이다.

## 3. 실제 스키마·Entity·DAO 관계

| 테이블 / Entity | 주요 키·관계·책임 |
|---|---|
| `sync_metadata` / `SyncMetadataEntity` | `scopeKey` PK. 사용자 해시·LMS term·학년도·학기·원본 범위, 현재 snapshot UUID, 성공/시도 시각, 시도 결과, 안전한 실패 코드 |
| `subjects` / `SubjectEntity` | UUID PK, `scopeKey` 인덱스. 스냅샷의 기술적 과목 참조와 원본 명칭. 공통 학교 과목 ID나 URL 필드 없음 |
| `subject_references` / `SubjectReferenceEntity` | `(subjectId, source, referenceKey)` PK. Subject FK **RESTRICT**. 시간표 소유와 향후 학습 참조를 독립적으로 표현 |
| `timetable_observations` / `TimetableObservationEntity` | UUID PK. 범위·snapshot UUID·스냅샷 내 순서, nullable Subject FK **RESTRICT**, 해석 필드와 원문 필드, M1.4 매칭 상태/이유/후보 수 |
| `class_sessions` / `ClassSessionEntity` | observation UUID PK/FK **CASCADE**, Subject FK **RESTRICT**. 범위, 요일·시각·강의실. 동일 시각 유일 제약 없음 |

`TimetableDao.read/observe`는 `@Transaction`과 Room `@Relation`으로 메타데이터·관찰·과목·세션을 하나의 일관된 읽기 단위로 반환한다. `SyncMetadataDao`는 범위별 조회·upsert를 제공한다. `SubjectStorageCoordinator`가 Subject 생성/소유/삭제, 시간표 교체, 실패 메타데이터와 전체 개인 캐시 삭제의 트랜잭션을 담당한다. Feature의 `RoomTimetableCache`가 도메인 스냅샷과 Entity를 변환한다. ViewModel은 DAO를 호출하지 않는다.

## 4. 사용자·학기·범위 및 안정 ID 부재

영속 범위는 `SHA-256(학번) + LMS Term ID + u-SAINT 학년도 + u-SAINT 학기 + source`이다. 길이를 접두한 각 필드를 조합해 키 충돌을 피하며 각 차원도 메타데이터에 별도로 저장한다. 학번 원문이나 인증 세대·비밀번호·토큰·쿠키는 DB에 저장하지 않는다. 해시는 익명화나 인증 수단이 아니다. Room 파일은 앱 전용 저장소에 있고 기존 `allowBackup=false`를 유지한다.

LMS 학습 범위는 source가 `learning`인 별도 조회 메타데이터를 사용할 수 있다. Subject의 출처 범위와 향후 학습 조회 범위는 같다고 가정하지 않는다. 공지의 실제 공개 범위 키는 M3 원본 검토 후 결정해야 한다.

매 정상 갱신마다 snapshot·Subject·관찰에 새로운 UUID를 발급한다. 이름, 교수, 분반 문자열, LMS ID, 배열 인덱스로 영속 Subject 동일성을 만들지 않는다. 순서는 해당 스냅샷 내부 표시 순서일 뿐이다. 기존 M1.3/M1.4가 제공한 Subject **객체 참조**만 `IdentityHashMap`으로 스냅샷 안에서 보존한다. 이름/교수 임시 그룹은 검증된 공통 과목이 아니며 다음 조회의 Subject와 결합하지 않는다.

복수 ClassSession·동시 수업·중복 관찰을 모두 저장한다. 이름/요일/시간이 불완전하면 관찰은 남고 유효하지 않은 Subject/ClassSession은 생성하지 않는다. 알 수 없는 요일 문자열, 공백 이름·강의실, 교수, 교시·교시 구간·실제 시각 원문도 보존한다. 이는 라이브러리 DTO에서 받은 값이며 원본 HTML이나 응답 본문 저장은 아니다. 배포 라이브러리 이전 단계에서 소실된 정보까지 복원하지는 않는다.

## 5. 공유 Subject 저장·삭제 계약

시간표 교체는 **그 범위의 관찰/세션과 `source=timetable` 소유 관계만** 삭제한다. 이후 새 스냅샷을 넣고 참조가 전혀 없는 기존 Subject만 제거한다. 판정에는 공통 참조·관찰·세션을 모두 확인한다. Subject FK에 `ON DELETE CASCADE`를 걸지 않았으므로 미래 학습 소속을 시간표 삭제에 따라 무조건 제거하지 않는다.

`retainLearningReference(scope, subjectId, referenceKey)`는 범위가 정확히 같은 기존 Subject에 학습 참조를 유지하는 최소 계약이다. 다른 사용자/학기의 키와 존재하지 않는 Subject는 거부한다. M2는 검증된 대응으로 확보한 **실제 기술 키**를 넘기고, 실제 학습 항목 삽입/삭제와 같은 트랜잭션 및 세대 장벽 안에서 참조를 관리해야 한다. 이름으로 찾아 연결하거나 재조회 사이 UUID를 자동 대응시켜서는 안 된다. 현재는 학습 항목 테이블이나 학습 원본이 없으며, 테스트의 합성 참조는 삭제 정책 검증용이다. 실제 M2 저장 완료를 뜻하지 않는다.

정상 0건에서도 학습 참조로 유지된 Subject는 남지만 S03 과목 목록에는 포함하지 않는다. 명시적 로그아웃은 모든 개인 참조와 캐시를 지우는 별도 권한 철회 절차다.

매칭 상태/이유/후보 수는 역사적 관찰값으로 저장한다. 현재 배포 DTO에 공유 ID·강좌 URL이 없으므로 만들지 않는다. URL은 영속화하지 않으며 과거 MATCHED 상태만으로 URL을 복원하지 않는다. 검증 근거 수명과 실제 URL 저장 정책은 후속 원본 검증이 필요하다.

## 6. 시간표와 마지막 성공 시각의 원자적 저장

1. `beginRequest("timetable")`로 기존 인증·학기·순번 문맥을 획득하고 현재 u-SAINT 조회 학기를 함께 캡처한다.
2. 해당 범위 캐시를 읽고 로딩 상태와 기존 데이터를 함께 표시한다. 외부 조회와 매칭은 쓰기 잠금 밖에서 기다린다.
3. 응답 학년도·학기를 검증한다. 최종 `commitIfCurrent` 안에서 선택된 u-SAINT 범위까지 다시 비교한다.
4. Room 트랜잭션에서 그 범위의 관찰/수업/시간표 소유 관계 교체, 안전한 Subject 정리, 성공 메타데이터 갱신을 수행한다.
5. Room 커밋 후 저장된 값을 다시 읽고 현재 인증·선택을 재검증해 게시한다. SQL 실패 시 롤백되며 원본 응답만으로 성공 화면을 만들지 않는다.

Room Flow도 저장 변경을 관찰한다. 관찰 알림이 늦게 처리되어 최신 저장을 덮는 것을 피하려고 **관찰 알림 후 기존 쓰기 장벽 안에서 최신 DB 값을 재조회**한다. 관찰 장벽은 별도 요청 범위 `timetable-cache`를 사용하므로 원본 `timetable` 요청 순번을 무효화하지 않는다. DB 복원에는 과거 로그인/선택 세대를 쓰지 않고 현재 문맥을 붙인다.

## 7. 성공·정상 0건·실패·부분 갱신

| 결과 | 데이터·성공 시각 | 시도 메타데이터·화면 |
|---|---|---|
| SUCCESS | 범위 전체 갱신, 성공 시각 갱신 | 실제 원본 요청 시작 시각, SUCCESS. Room 결과 표시 |
| EMPTY | 해당 시간표만 비움, 성공 시각 갱신 | EMPTY. 정상 빈 상태, 다른 범위와 학습 참조 보존 |
| NETWORK / SERVICE | 기존 스냅샷·성공 시각 유지 | FAILED 및 안전한 enum 코드·시도 시각. 캐시와 실패 안내를 함께 표시 |
| SCOPE_MISMATCH | 기존 스냅샷·성공 시각 유지, 응답 저장 안 함 | FAILED. 0건 성공으로 해석하지 않음 |
| EXPIRED | 즉시 인증 무효화 후 기존 로그아웃 정리 | 인증 화면 전환. 삭제될 캐시에 실패 메타데이터를 추가하지 않음 |
| Room 읽기/저장 실패 | 네트워크 성공으로 게시하지 않음 | STORAGE 안내, 기존 메모리 데이터가 있으면 보존. DB 자체 실패라 실패 메타데이터도 저장 불가할 수 있음 |

성공 시각과 시도 시각은 별도다. 실패는 성공 시각을 바꾸지 않는다. DB 시간은 epoch milliseconds이며 기기 시계 기준이다. 요청 순서는 시계가 아니라 기존 순번·세대로 판정한다. 진행 중 로딩은 UI 상태이고 완료된 시도 결과만 영속화한다.

M1.4 catalog 미확보/실패는 시간표 원본의 정상 조회를 실패로 바꾸지 않고 미연결 매칭 사유로 보존한다. 이번에는 실제 조회 범위가 시간표 하나이므로 여러 원본의 부분 성공을 집계하는 시스템은 없다. M2/M3는 각 범위의 성공·실패를 따로 기록해야 한다. 응답 본문·인증정보·외부 오류 문자열은 실패 메타데이터에 쓰지 않는다.

## 8. 사용자·학기·세대·요청 순번 경합

기존 `AuthSession` 사용자/로그인 세대와 `SemesterRequestContext`의 LMS Term ID·선택 세대·조회 범위·순번을 그대로 사용한다. 요청에서 캡처한 u-SAINT 학년도·학기는 현재 저장된 선택과 별도 비교한다. 같은 LMS ID를 다른 u-SAINT 학기에 재연결해도 과거 응답은 저장하지 않는다.

A→B→A, 같은 사용자 재로그인, 사용자 A→B, 동일 범위 역순 응답은 기존 `commitIfCurrent`가 거부한다. 최종 커밋이 끝난 후에도 인증/선택을 재검사해 저장 도중 철회된 요청을 화면에 게시하지 않는다. 캐시 복원은 현재 인증/선택 세대를 검사하며, 학기 적용이 잠금을 기다리는 동안 읽기가 끝나더라도 적용된 다른 학기 화면에 이전 데이터를 표시하지 않는다. 기존 ViewModel의 독립적인 인증·선택 검증도 유지했다.

## 9. 로그아웃과 삭제 직렬화

추가 Mutex는 없다. 잠금 순서는 기존 학기 `writes` → Room transaction이고 반대 순서로 학기 API를 부르는 생산 코드는 없다.

1. `AuthRepositoryImpl.logout/expire`가 인증과 접근 권한을 즉시 무효화한다. ViewModel/Navigation은 이 상태로 개인 데이터 표시를 차단한다.
2. 인증 Repository의 기존 정리 장벽이 진행 중 LMS 작업 정리를 기다린다. 새 계정 로그인은 이때부터 차단된다.
3. `SemesterRepositoryImpl.clearForLogout { ... }`가 기존 `writes` 잠금을 획득한다. 진행 중 Room 쓰기·복원이 이미 잠금을 잡았으면 끝날 때까지 기다린다.
4. 선택 메모리/요청을 무효화하고 Room의 관찰→수업 cascade→공통 참조→Subject→메타데이터를 한 트랜잭션으로 삭제한다. 이어 기존 DataStore 선택을 삭제한다.
5. 둘 다 성공한 경우에만 cleanup 성공을 알리고 새 로그인을 허용한다. 실패하면 CLEANUP 상태로 차단하며 기존 로그아웃/정리 재시도로 다시 수행한다.

Room과 DataStore는 서로 다른 저장소여서 하나의 디스크 트랜잭션은 아니다. Room 삭제 후 DataStore 삭제가 실패해도 다음 로그인은 차단되고 재시도는 안전하다. **정리 중 프로세스 강제 종료를 가로지르는 영속 cleanup 장벽은 구현/검증하지 않았다.** 프로세스 종료·전원 차단·디스크 손상·강제 종료 직후 다른 계정 로그인까지 완전히 보장했다고 주장하지 않는다. 해당 범위에는 영속 정리 표식과 시작 시 재시도 정책 검토가 필요하다.

동일 사용자 재로그인 복원은 **명시적 로그아웃 없이 프로세스/Repository가 재생성되어 기존 DB·선택 설정이 남아 있는 경우**다. 정상 로그아웃/인증 만료는 캐시와 선택을 삭제하므로 그 직후 재로그인에서는 삭제한 캐시를 복원하지 않는다. 두 요구를 혼동해 로그아웃 뒤 개인 정보를 남기는 동작을 추가하지 않았다.

## 10. 테스트와 빌드 실행 결과

최종 전체 실행은 종료 코드 0, **BUILD SUCCESSFUL in 3m 38s**였다. 중간 실행과 최종 결과를 구분하며 실행하지 않은 학교 실계정 검증은 통과로 표시하지 않는다.

```powershell
$env:JAVA_HOME = 'C:/Program Files/Unity/Hub/Editor/6000.3.21f1/Editor/Data/PlaybackEngines/AndroidPlayer/OpenJDK'
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug :app:connectedDebugAndroidTest --continue --max-workers=2 --console=plain
git diff --check
```

| 검사 | 최종 결과 |
|---|---|
| `:app:testDebugUnitTest` | **95개 통과**, 실패/오류/건너뜀 0. 기존 86개 + 신규 캐시 경합 9개 |
| `:app:assembleDebug` | 성공 |
| `:app:assembleDebugAndroidTest` | 성공 |
| `:app:lintDebug` | 성공, 오류 0 / 경고 30 |
| `:app:connectedDebugAndroidTest` | Pixel_8_Pro API 36 / Android 16 x86_64, **28개 통과**, 실패/오류/건너뜀 0. 기존 18개 + Room 9개 + S03 1개 |
| `git diff --check` | 통과. 신규 파일을 포함한 21개 파일의 후행 공백 검사도 통과 |

최종 증빙은 Git 제외 `.local/verification-complete.log`, `app/build/test-results/testDebugUnitTest`, `app/build/outputs/androidTest-results/connected/debug`, `app/build/reports/lint-results-debug.xml`이다. APK는 `app/build/outputs/apk/debug/app-debug.apk`다. 기존 인증·학기·시간표·매칭 JVM/Android 테스트를 유지했다.

초기 빌드에서 Room/KSP 코드 생성·JVM·APK·계측 APK·Lint가 성공했다. 이후 전체 계측 실행에서 기존 S03 테스트가 Room 비동기 저장을 기다리지 않아 1건 실패했다. 실제 저장 후 ViewModel 데이터가 준비되는 것을 기다리도록 수정했다. 테스트 삭제나 검증 조건 제거, Lint 억제는 하지 않았다.

그다음 실행은 기존 Navigation 테스트 중 네이티브 렌더러 `libhwui.so / RenderNode::~RenderNode`의 Scudo 메모리 오류로 프로세스가 충돌했다. Room 실패 스택은 없었으며 이를 통과로 집계하지 않았다. 코드·검사를 비활성화하지 않고 전체 명령을 다시 실행한 최종 결과가 위의 28개 성공이다. 이 재실행 성공만으로 에뮬레이터 렌더러 충돌 원인을 해결했다고 주장하지 않는다. 중간 기록은 `.local/verification-initial.log`, `verification-full.log`, `verification-final.log`에 남아 있다.

Lint 경고 30개에는 기존 의존성·BC 보안 경고 등과 새 Room 의존성의 최신 버전/버전 카탈로그 권고 8개가 포함된다. Kotlin metadata 관련 기존 D8 경고와 Gradle 폐기 예고도 남는다. 버전 임의 업그레이드, baseline 추가, 보안 검사 비활성화로 숨기지 않았다.

### 수용 사례 대응

| 요청 사례 | 검증 근거 |
|---|---|
| 1~3 저장·화면/Repository 재진입·동일 사용자 프로세스 재로그인 | JVM `cacheRestoresOnRepositoryRecreationAndSameUserProcessRelogin`, Room `fileDatabaseReopenRestoresSameUserWithoutPersistingLoginGenerationsOrUrls`, Room 기반 S03 UI |
| 4 다른 사용자/학기/범위 | Room `everyScopeDimensionIsIsolatedAndRefreshIssuesNewInternalKeys`, JVM 학기 전환 및 기존 Repository 회귀 |
| 5~7 복수·겹침·불완전 원문 | Room `realRoomRoundTripKeepsMultipleOverlappingSessionsAndIncompleteObservations`, `unrecognizedAndBlankSourceFieldsSurviveWithoutInventingDomainValues` |
| 8 공유 ID·URL 생성 금지 | 스냅샷 UUID 재발급 검사, 기존 M1.4 matcher 테스트, Room 파일 재개방 URL 미복원 |
| 9~10 정상 0건·학습 참조 유지 | Room `normalEmptyRemovesOnlyTimetableOwnershipAndRetainsPinnedLearningSubject`, FK RESTRICT·범위 참조 검사. 실제 학습 항목 동기화는 미구현 |
| 11~13 실패 캐시·성공 시각·시도 결과 | Room `failedAttemptPreservesSnapshotAndSuccessAndPersistsSafeMetadataOnly`, JVM `failuresAndNormalEmptyPersistDifferentAttemptResults`, 신규 S03 실패/0건 UI |
| 14 원자성 | Room `databaseFailureRollsBackDataAndSuccessMetadataTogether`: 실제 PK 제약 위반 후 데이터·성공 메타데이터 전체 동일 |
| 15 DB 저장 실패 표시 | JVM `failedDatabaseWriteNeverPublishesNetworkSuccess`, 실패 메타데이터/읽기 실패·복구 검사 |
| 16~19 A→B→A·역순·동일/다른 사용자 재로그인 | 기존 `TimetableRepositoryTest`가 Fake 캐시를 사용해 그대로 회귀, 신규 실제 저장 호출 수 검사 |
| 20 쓰기 직전 로그아웃 | JVM `logoutBeforeWriteRejectsOldResponseAndDeletionFailureBlocksNextLoginUntilRetry` |
| 21 쓰기 도중 로그아웃 | JVM `logoutDuringWriteWaitsThenErasesAndCannotPublishOldUserResult`, Room `suspendedRealTransactionAndLogoutDeletionAreSerializedByExistingBarrier`: 실제 트랜잭션을 연 채 중단한 뒤 삭제 순서 검사 |
| 22 삭제 실패·로그인 차단·재시도 | 위 JVM 정리 실패 테스트 및 기존 인증/학기 정리 테스트. 실제 디스크 손상 유도는 미실행 |
| 23 구 요청의 새 사용자 오염 방지 | 기존 지연 catalog/응답 테스트, 신규 로그아웃 전후 캐시 비움 검사 |
| 24 복원 중 계정·학기 변경 | JVM `cacheReadDuringLogoutCannotRestoreOrOvertakeCleanup`, `semesterChangeDuringRestoreWaitsForBarrierAndNeverShowsOtherSemesterCache` |
| 25 오래된 링크 복원 금지 | Room 파일 재개방 MATCHED 결과에서 URL null 검사, 기존 M1.4 불확실 재매칭 URL 제거 검사 |

## 11. 실제 학교 계정 및 실행 한계

학교 계정 로그인·실시간 시간표 수집·공식 u-SAINT 대조·실제 네트워크 단절은 실행하지 않았다. 자동 테스트는 합성 계정·응답·참조만 사용한다. 실제 학교 데이터나 인증정보는 로그/저장소에 추가하지 않았다.

배포 DTO에는 검증된 공유 과목 키·분반·LMS 강좌 URL이 없다. 운영 경로는 이를 만들지 않는다. M1.3 외부 파서가 요일을 기본값으로 바꾸는 문제도 그대로 남는다. 저장되는 요일은 API 해석값이며 정확한 현재/다음 수업의 근거로 검증되었다고 주장하지 않는다. 실제 프로세스 강제 종료/OS 복구와 최소 API 기기의 실행은 별도 검증 대상이다.

## 12. 후속 인계 및 변경 파일

- **M1.6:** Repository의 Room 기반 `TimetableState`·로딩·실패·마지막 성공 시각을 재사용한다. 스냅샷 UUID와 세션 기술 키는 새 조회마다 달라질 수 있으므로 과거 상세 진입 키를 현재 항목으로 임의 대체하지 않는다. 주간 그리드·S04는 미구현이다.
- **M2:** 같은 Subject 테이블과 저장 조정자를 사용하되 실제 학습 항목 FK는 RESTRICT로 설계하고, 학습 참조 수명/철회와 실제 항목을 같은 트랜잭션으로 저장해야 한다. 사용자/학기/출처·검증된 대응을 검사하고 시간표 교체에 따라 학습 소속을 삭제하지 않는다. 학습 테이블 추가 시 로그아웃 정리도 학습 항목→참조→Subject 순서로 확장해야 한다. 현재 매칭 근거 부재를 임의 해결하지 않는다.
- **M4:** 원본 성공 시각과 시도 결과는 서로 다르다. 위젯/Worker도 인증·선택 세대 및 저장/삭제 장벽을 재사용해야 한다. 현재 위젯 갱신 이벤트·Worker·Glance는 없다.
- **인증 후속:** 프로세스를 가로지르는 정리 재개는 별도 검토 대상이다. 현재 장벽의 보장은 실행 중인 프로세스와 테스트된 직렬화 범위다.

변경 영역은 `app/build.gradle.kts`, `app/schemas/`, `core/database/`, `core/sync/`, `feature/timetable/data/cache/`, `TimetableRepositoryImpl`, 원본 필드 보존용 `TimetableMapper`/시간표 계약, S03 ViewModel의 저장 실패 안내, Application의 Room 조립과 로그아웃 연결, `SemesterRepositoryImpl.clearForLogout`의 정리 콜백이다. 테스트는 JVM Fake 캐시·경합 테스트, 기존 시간표 테스트의 명시적 캐시 주입, 실제 Room 계측 테스트와 S03 Room 기반 회귀다. 기존 7개 업무 도메인 클래스는 수정하지 않았다.

초기 구현 완료 시 Git 상태는 지정 브랜치/HEAD를 유지한 **수정 9개 + 신규 12개, 총 21개 파일의 미스테이징 변경**이었다. 당시 스테이징·Commit·Push·PR 생성·main 병합은 하지 않았다. 로컬 SDK 설정·실행 로그·APK·빌드 산출물은 Git 제외다.

## 13. Commit·Push 전 최종 검토

후속 요청에서 사용자가 현재 브랜치의 최종 검토 및 Commit·Push를 명시 승인했다. PR 생성·main 병합·Issue 종료·후속 기능 및 다른 Worktree 수정은 승인 범위에 포함하지 않는다.

- 실제 Coordinator·DAO·내보낸 스키마에서 Subject FK는 RESTRICT, 관찰→세션만 CASCADE이며 FK 검색 열에 PK 선두 열 또는 인덱스가 있음을 확인했다. 데이터·성공 시각은 동일 Room 트랜잭션이며 실패 메타데이터는 기존 snapshot/성공 시각을 유지한다.
- Repository의 사용자·LMS Term·선택 세대·요청 순번 및 현재 u-SAINT 범위 검사, 기존 학기 쓰기 장벽과 인증 cleanup 연결을 재검토했다. 로그아웃 중 쓰기 완료 이후 삭제, 삭제 실패 시 다음 로그인 차단, Subject 학습 참조 보존과 URL 미복원을 확인했다.
- S03 상태 연결과 복원/로그아웃 테스트를 확인했다. 동일 사용자 프로세스 재로그인 테스트는 logout 없이 새 Fixture를 만들고, 파일 DB 테스트는 close/reopen으로 복원한다. 명시적 로그아웃 테스트는 삭제와 미복원을 기대한다. 문서·테스트 간 캐시 정책 충돌은 발견하지 못했다.
- 실행 코드·테스트·빌드 설정은 이 최종 검토에서 수정하지 않았다. 문서만 보강했으며 10절의 실제 최종 실행 로그와 JUnit XML의 **JVM 95개·Android 28개 성공**, APK·계측 APK·Lint 성공을 재확인했다. 이번 검토에서 Gradle 검사를 새로 실행했다고 보고하지 않는다. `git diff --check`와 스테이징 검사·민감정보 검사는 이번에 실행한다.

### M1.4 22개 → M1.5 30개 Lint 경고 비교

M1.4 Worktree의 `app/build/reports/lint-results-debug.xml`은 읽기만 했으며 M1.5의 같은 경로 XML과 비교했다. 경고 인스턴스 수는 정확히 **22 → 30**이다. 파일 위치 이동은 같은 의존성 선언으로 대응시켰다. 증가분은 다음 8개다.

| 파일·행 | 대상 | 증가한 경고 | 위험 판단·조치 |
|---|---|---|---|
| `app/build.gradle.kts:52` | room-runtime 2.8.4 | GradleDependency + UseTomlInstead | 낮음: 2.8.5 업데이트 및 버전 카탈로그 사용 권고. 검증한 2.8.4 유지 |
| `app/build.gradle.kts:53` | room-ktx 2.8.4 | GradleDependency + UseTomlInstead | 낮음: 위와 같음 |
| `app/build.gradle.kts:54` | room-compiler 2.8.4 | GradleDependency + UseTomlInstead | 낮음: 위와 같음. 실제 KSP 코드 생성·컴파일 성공 |
| `app/build.gradle.kts:55` | room-testing 2.8.4 | GradleDependency + UseTomlInstead | 낮음: 위와 같음. 실제 Room 계측 실행 성공 |

새로운 보안·데이터 손실·Room 스키마 경고는 없다. 기존 22개에는 BC `bcpkix-jdk18on:1.78.1` 내부의 `TrustAllX509TrustManager`와 Manifest의 `DataExtractionRules`가 그대로 포함된다. 앱에 새 trust-all TLS 정책을 넣거나 보안 검사를 끄지 않았으며 기존 `allowBackup=false`도 유지했다. 이 두 기존 경고를 이번 Room 구현이 해결했다고 주장하지 않는다. 의존 라이브러리 내부 TLS 경로의 포괄 감사와 제조사별 기기 이전/백업 동작 검증은 미실행이다. 경고 억제·baseline 추가나 요청 범위 밖 라이브러리 업그레이드는 하지 않았다.

커밋 대상은 위 21개 M1.5 파일뿐이다. 합성 테스트의 계정·과목·URL과 실제 인증정보·학교 개인 원본을 구분해 검토하며, SDK 설정·로그·DB 파일·APK·빌드 산출물은 포함하지 않는다. 커밋 SHA 및 로컬/원격 일치 결과는 Git 이력과 최종 보고에서 확인한다.
