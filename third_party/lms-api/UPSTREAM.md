# Upstream Provenance — `:lms-api` (Patched `io.github.chlwhdtn03:lms:1.6.13`)

| Field | Value |
|---|---|
| Upstream Repository | `https://github.com/chlwhdtn03/LMS-API` |
| Upstream License | Apache License, Version 2.0 (`Apache-2.0`) |
| Upstream Release / Tag | `1.6.13` (published 2026-10-08; latest on Maven Central & GitHub as of 2026-11-24) |
| Upstream Commit SHA | `3e8b98685322ba03fc5c32693e8745cef8af6ff9` |
| Source Archive | Maven Central `io.github.chlwhdtn03:lms-android:1.6.13-sources.jar` |
| Source Archive SHA-256 | `628088cc0906bb6d85199fba8a66c735a04d9987678904c09281d01ebe5e4670` |
| Patch Record | `docs/verification/patches/lms-api-1.6.13-timetable-day-parser.patch` |

## Modified Files (3 of 66 Upstream Kotlin Files)

1. `src/commonMain/kotlin/io/github/chlwhdtn03/data/Lms/Timetable.kt`
2. `src/commonMain/kotlin/io/github/chlwhdtn03/internal/TimetableService.kt`
3. `src/commonMain/kotlin/io/github/chlwhdtn03/internal/TodoSnapshotTracker.kt` — disables analytics regardless of identifier/sampling; HTTP payloads, endpoint and project key removed.

All other 63 Kotlin files (`LmsApi`, `LmsAuthService`, `LmsCourseService`, `TodoService`, `WebDynproService`, etc.) are kept verbatim from `lms-android-1.6.13-sources.jar`. Login, term, learning query/mapping and session policies remain untouched. New `src/androidUnitTest/.../TodoSnapshotPrivacyTest.kt` verifies that explicit synthetic identifiers and forced sampling cannot send requests or retain analytics state; run `:lms-api:testDebugUnitTest` alongside the app JVM suite.

## Upgrade / Retirement Path

When `chlwhdtn03/LMS-API` publishes an official release (`1.6.14+`) that resolves D1~D4 and R3:
1. Replace `implementation(project(":lms-api"))` in `app/build.gradle.kts` with `implementation("io.github.chlwhdtn03:lms:<version>")`.
2. Remove `include(":lms-api")` from `settings.gradle.kts` and delete `third_party/lms-api/`.
3. Re-run `LmsTimetableParserTest`, `M53SourceValidationAndSecurityTest` and the analytics-denial regression. Do not retire the local privacy patch unless the replacement guarantees no learning analytics transmission; default-null identifiers alone do not replace this policy.
