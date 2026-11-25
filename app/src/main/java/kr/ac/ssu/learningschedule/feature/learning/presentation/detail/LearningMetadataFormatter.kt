package kr.ac.ssu.learningschedule.feature.learning.presentation.detail

internal fun formatSubmissionMethod(raw: String?): String? = raw?.split(',')
    ?.map { it.trim() }?.filter { it.isNotBlank() }?.map { method ->
        when (method) {
            "online_upload" -> "파일 업로드"
            "online_text_entry" -> "텍스트 입력"
            "online_url" -> "웹사이트 주소"
            "external_tool" -> "외부 도구"
            "on_paper" -> "직접 제출"
            "none" -> "제출 없음"
            "media_recording" -> "미디어 녹음"
            "student_annotation" -> "문서 주석"
            "discussion_topic" -> "토론"
            "online_quiz" -> "퀴즈"
            else -> "기타 방식 · LMS에서 확인"
        }
    }?.distinct()?.joinToString(" · ")?.takeIf { it.isNotBlank() }
