package kr.ac.ssu.learningschedule.core.ui.text

/** Keep the room number together on its own line; preserve the original building text. */
fun classroomDisplayText(value: String): String = value.replace(
    Regex("[ \\t]+(?=[A-Za-z]?[0-9]+(?:[-/][0-9]+)*(?:호)?$)"), "\n")
