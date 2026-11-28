package kr.ac.ssu.learningschedule.feature.timetable

import kr.ac.ssu.learningschedule.core.ui.text.classroomDisplayText
import org.junit.Assert.assertEquals
import org.junit.Test

class ClassroomTextTest {
    @Test fun roomNumbersStayTogetherWithoutLosingBuildingInformation() {
        assertEquals("정보과학관\n215호", classroomDisplayText("정보과학관 215호"))
        assertEquals("정보과학관\n215", classroomDisplayText("정보과학관 215"))
        assertEquals("숭덕경상관\nB101호", classroomDisplayText("숭덕경상관 B101호"))
        assertEquals("온라인 강의실", classroomDisplayText("온라인 강의실"))
    }
}
