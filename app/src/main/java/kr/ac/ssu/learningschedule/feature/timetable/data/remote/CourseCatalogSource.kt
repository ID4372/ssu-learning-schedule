package kr.ac.ssu.learningschedule.feature.timetable.data.remote

import io.github.chlwhdtn03.data.Lms.Subject
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterRequestContext
import kr.ac.ssu.learningschedule.feature.timetable.data.matching.CourseCatalog
import kr.ac.ssu.learningschedule.feature.timetable.data.matching.CourseCatalogAvailability
import kr.ac.ssu.learningschedule.feature.timetable.data.matching.LmsCourseIdentity

/** Input seam for scoped metadata, not another transport or repository. */
fun interface CourseCatalogSource {
    suspend fun load(context: SemesterRequestContext): CourseCatalog
}

/**
 * Public getSubjects also fetches assignments/videos/attendance; this milestone excludes those
 * calls. There is no public metadata-only API. Keep this explicit until a verified minimal
 * source is available through the existing LmsGateway. Do not invent a direct HTTP client.
 */
object UnavailableCourseCatalogSource : CourseCatalogSource {
    override suspend fun load(context: SemesterRequestContext): CourseCatalog =
        CourseCatalog(context, availability = CourseCatalogAvailability.UNAVAILABLE)
}

/** For already-obtained, context-verified DTOs. Does not fetch learning items or synthesize links. */
object LmsCourseIdentityMapper {
    fun fromApi(value: Subject): LmsCourseIdentity = LmsCourseIdentity(
        id = value.id, termId = value.termId, name = value.name, professor = value.professor
    )
}
