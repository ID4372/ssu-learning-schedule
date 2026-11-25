package kr.ac.ssu.learningschedule.feature.timetable.data.cache

import kr.ac.ssu.learningschedule.core.sync.SyncFailureCode
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableFailure

/** The same wire-code contract is used by Room writes and restoration. */
internal object TimetableFailureCodec {
    fun encode(failure: TimetableFailure): SyncFailureCode = when (failure) {
        TimetableFailure.NETWORK -> SyncFailureCode.NETWORK
        TimetableFailure.EXPIRED -> SyncFailureCode.EXPIRED
        TimetableFailure.SERVICE -> SyncFailureCode.SERVICE
        TimetableFailure.SCOPE_MISMATCH -> SyncFailureCode.SCOPE_MISMATCH
        TimetableFailure.STORAGE -> SyncFailureCode.STORAGE
        TimetableFailure.PARSE -> SyncFailureCode.PARSE
        TimetableFailure.SESSION -> SyncFailureCode.SESSION
        TimetableFailure.TIMEOUT -> SyncFailureCode.TIMEOUT
    }

    fun decode(code: String): TimetableFailure = when (SyncFailureCode.valueOf(code)) {
        SyncFailureCode.NETWORK -> TimetableFailure.NETWORK
        SyncFailureCode.EXPIRED -> TimetableFailure.EXPIRED
        SyncFailureCode.SERVICE -> TimetableFailure.SERVICE
        SyncFailureCode.SCOPE_MISMATCH -> TimetableFailure.SCOPE_MISMATCH
        SyncFailureCode.STORAGE -> TimetableFailure.STORAGE
        SyncFailureCode.PARSE -> TimetableFailure.PARSE
        SyncFailureCode.SESSION -> TimetableFailure.SESSION
        SyncFailureCode.TIMEOUT -> TimetableFailure.TIMEOUT
    }
}
