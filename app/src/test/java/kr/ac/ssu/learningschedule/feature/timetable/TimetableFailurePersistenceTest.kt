package kr.ac.ssu.learningschedule.feature.timetable

import kr.ac.ssu.learningschedule.feature.timetable.data.cache.TimetableFailureCodec
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableFailure
import org.junit.Assert.assertEquals
import org.junit.Test

class TimetableFailurePersistenceTest {
    private fun roundTrip(failure: TimetableFailure) =
        assertEquals(failure, TimetableFailureCodec.decode(TimetableFailureCodec.encode(failure).name))

    @Test fun parserFailureSurvivesPersistenceInsteadOfBecomingStorageFailure() = roundTrip(TimetableFailure.PARSE)
    @Test fun sessionFailureSurvivesPersistenceInsteadOfBecomingStorageFailure() = roundTrip(TimetableFailure.SESSION)
    @Test fun timeoutSurvivesPersistenceInsteadOfBecomingStorageFailure() = roundTrip(TimetableFailure.TIMEOUT)
    @Test fun existingStoredCodesRemainCompatible() {
        for (failure in listOf(TimetableFailure.NETWORK, TimetableFailure.EXPIRED,
            TimetableFailure.SERVICE, TimetableFailure.SCOPE_MISMATCH, TimetableFailure.STORAGE)) roundTrip(failure)
    }
    @Test fun everyFailureIncludingDetailedParserCodesHasACompleteStorageRoundTrip() {
        TimetableFailure.entries.forEach(::roundTrip)
    }
}
