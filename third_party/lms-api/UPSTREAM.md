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

## Modified Files (10 of 66 Upstream Kotlin Files)

1. `src/commonMain/kotlin/io/github/chlwhdtn03/data/Lms/Timetable.kt`
2. `src/commonMain/kotlin/io/github/chlwhdtn03/internal/TimetableService.kt`
3. `src/commonMain/kotlin/io/github/chlwhdtn03/internal/TodoSnapshotTracker.kt` — disables analytics regardless of identifier/sampling; HTTP payloads, endpoint and project key removed.

4. `src/commonMain/kotlin/io/github/chlwhdtn03/LmsApi.kt` — bounded HTTP/operation deadlines, opaque session export and server-verified restore, lazy private-portal preparation, learning-list entry point and fixed timetable failures.
5. `src/commonMain/kotlin/io/github/chlwhdtn03/data/Lms/AssignmentDetail.kt` — absent points stay unknown.
6. `src/commonMain/kotlin/io/github/chlwhdtn03/data/Lms/TodoList.kt` — optional points and submission types.
7. `src/commonMain/kotlin/io/github/chlwhdtn03/internal/AssignmentTodoPolicy.kt` — preserve already fetched detail metadata.
8. `src/commonMain/kotlin/io/github/chlwhdtn03/internal/LmsAuthService.kt` — defer u-SAINT preparation, require HTTP 200 for identity verification, redact session printing.
9. `src/commonMain/kotlin/io/github/chlwhdtn03/internal/TodoService.kt` — add a bounded learning-list path; retain the existing public TODO/comparison semantics.
10. `src/commonMain/kotlin/io/github/chlwhdtn03/internal/WebDynproService.kt` — attribute parsing independent of quoting/order and same-origin HTTPS form validation.

The other 56 upstream Kotlin files remain unchanged. New local helpers are `BoundedRequests.kt`, `HtmlControls.kt`, `StoredLmsSession.kt` and `TimetableHtml.kt`. The runtime changes relative to main f826eac5 are recorded in `docs/verification/patches/lms-api-runtime-session-learning.patch`; the older parser patch remains historical provenance. Application encryption, logout recovery and acceptance limits are documented in `docs/verification/M5_실기기_발견_문제_수정_2026-11-26.md`. New `src/androidUnitTest/.../TodoSnapshotPrivacyTest.kt` verifies that explicit synthetic identifiers and forced sampling cannot send requests or retain analytics state; run `:lms-api:testDebugUnitTest` alongside the app JVM suite.

## Upgrade / Retirement Path

When `chlwhdtn03/LMS-API` publishes an official release (`1.6.14+`) that resolves D1~D4 and R3:
1. Replace `implementation(project(":lms-api"))` in `app/build.gradle.kts` with `implementation("io.github.chlwhdtn03:lms:<version>")`.
2. Remove `include(":lms-api")` from `settings.gradle.kts` and delete `third_party/lms-api/`.
3. Re-run `LmsTimetableParserTest`, `RuntimeRegressionTest`, `SessionRestoreTest`, `M53SourceValidationAndSecurityTest`, metadata/migration tests and the analytics-denial regression. Preserve verified session restoration, bounded reads and source metadata when replacing the local module. Do not retire the local privacy patch unless the replacement guarantees no learning analytics transmission; default-null identifiers alone do not replace this policy.

## Presentation-corner parsing follow-up (2026-11-26)

`TimetableService.kt` normalizes a leading empty corner only when unnumbered headers, a time column, ordered weekdays, a complete cc grid and period text all agree. It rejects real selector columns and ambiguous layouts. Synthetic 15-session coverage is not official-account acceptance. See `docs/verification/M5_시간표_빈_모서리_파서_보강_2026-11-26.md`; the cumulative runtime patch above includes this follow-up.

The cumulative runtime patch is a zero-context unified diff; use `git apply --unidiff-zero --check` before applying it to the stated base.

## Identified partial-response follow-up (2026-11-26)

The optional-end-tag follow-up recognizes the HTML-syntax cell/row/section termination boundaries in `TimetableHtml.kt`, including tbody/tfoot ending at a table end. Required table end tags, nested-table scope, exact weekday mapping and ambiguity rejection are retained. An earlier negative fixture treated a legally omitted td end tag as invalid; that expectation is corrected, while conflicting weekday and missing-table-end rejection remain tested. See `docs/verification/M5_시간표_생략_종료태그_수정_2026-11-26.md`.

The D3 follow-up reads a complete fresh response before consulting the initial placeholder. A malformed/ambiguous initial page cannot block an otherwise valid new timetable. Unresolved failures include a bounded numeric-only structural report that can be copied by an explicit tap in debug QA builds. No parsing assumptions were loosened based on the D2 report alone. See `docs/verification/M5_시간표_상세_익명_진단_2026-11-26.md` for the format, limits and remaining physical acceptance.

See also the header-ownership follow-up in `docs/verification/M5_시간표_헤더_소유권_보강_2026-11-26.md`. New local helper `TimetableHtml.kt` preserves structural ownership across nested layout tables. The table's SAP content body and `rt="2"` header row take precedence over surrounding decorative thead rows. Header tooltip LSData field 7 is no longer treated as caption text; caption text field 1 and visible labels are used. Exact control/body identities, or a unique semantic table, determine selection. Ambiguous tables and duplicate column identities are rejected. This implementation was written locally; public rusaint/wdpe sources were consulted for the SAP control/body/header/caption contract and are linked in the verification record. No additional library dependency was introduced.

The v0.1.1 device candidate still reported a missing weekday header. `TimetableService.kt` now reuses the initial table's header only when a new table/body carries its exact, unique DOM ID and contains no explicit header. New response rows exclusively replace old courses. Changed requested scope cannot borrow old year/term controls. A focus-only response fails instead of clearing the timetable. `Timetable.kt` and `LmsApi.kt` convey a fixed structural counter code on parser failure; the app accepts only that bounded format, retains it in memory for that attempt and displays it in debug QA builds. No DOM ID, text, HTML, course name, account value or response hash is included. This is synthetic coverage, not proof of the current phone's response format.
