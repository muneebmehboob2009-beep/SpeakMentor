package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class CoachMode(val label: String, val shortHint: String) {
    MOCK_INTERVIEW("Interview", "Live Q&A with mistake correction"),
    TOPIC_RESEARCH("Topic Research", "Google Search research + questions"),
    BEST_ANSWER("Best Answer", "Ideal answer tailored to your interest"),
    URDU_COACH("Urdu → English", "Convert Urdu thoughts to interview English"),
    SAVED_QUIZ("Saved Quiz", "Practice all saved questions from your bank");

    companion object {
        fun fromRaw(raw: String): CoachMode =
            entries.firstOrNull { it.name == raw } ?: MOCK_INTERVIEW
    }
}

enum class QaSource(val label: String) {
    CHAT("Chat"),
    URDU_COACH("Urdu Coach"),
    MANUAL("Manual"),
    TOPIC_RESEARCH("Research");

    companion object {
        fun fromRaw(raw: String): QaSource =
            entries.firstOrNull { it.name == raw } ?: MANUAL
    }
}

enum class MessageRole {
    USER,
    TEACHER,
    SYSTEM;

    companion object {
        fun fromRaw(raw: String): MessageRole =
            entries.firstOrNull { it.name == raw } ?: TEACHER
    }
}

enum class TeacherStyle(val label: String, val instruction: String) {
    ENCOURAGING(
        "Encouraging Teacher",
        "Be warm, patient, and encouraging like a caring English teacher who gently corrects mistakes and celebrates progress."
    ),
    STRICT_EXAMINER(
        "Strict Interviewer",
        "Act like a sharp, realistic corporate interviewer who catches even small grammar slips, filler words, and vague answers."
    ),
    CASUAL_PARTNER(
        "Conversational Coach",
        "Speak naturally like a friendly senior mentor helping the student build everyday spoken fluency and confidence."
    );

    companion object {
        fun fromRaw(raw: String): TeacherStyle =
            entries.firstOrNull { it.name == raw } ?: ENCOURAGING
    }
}

@Keep
@IgnoreExtraProperties
data class SavedQa(
    @DocumentId val id: String = "",
    val userId: String = "",
    val question: String = "",
    val bestAnswer: String = "",
    val topic: String = "General",
    val source: String = QaSource.MANUAL.name,
    val notes: String = "",
    val urduSource: String = "",
    val practiceCount: Long = 0L,
    val lastScore: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val sourceEnum: QaSource get() = QaSource.fromRaw(source)
}

@Keep
@IgnoreExtraProperties
data class InterviewSession(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "Interview Practice",
    val mode: String = CoachMode.MOCK_INTERVIEW.name,
    val topic: String = "General",
    val questionCount: Long = 0L,
    val averageScore: Long = 0L,
    val summary: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val modeEnum: CoachMode get() = CoachMode.fromRaw(mode)
}

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val role: String = MessageRole.TEACHER.name,
    val text: String = "",
    val correctedText: String = "",
    val mistakes: List<String> = emptyList(),
    val improvementTip: String = "",
    val bestAnswer: String = "",
    val nextQuestion: String = "",
    val urduTranslation: String = "",
    val score: Long = 0L,
    val groundingSources: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
) {
    val roleEnum: MessageRole get() = MessageRole.fromRaw(role)
}

data class GroundingSource(
    val title: String,
    val url: String,
) {
    fun toStorageString(): String = "${title.replace("|", " ").take(120)}|${url.take(350)}"

    companion object {
        fun fromStorageString(raw: String): GroundingSource? {
            val parts = raw.split("|", limit = 2)
            if (parts.size != 2 || parts[1].isBlank()) return null
            val safeUrl = parts[1].trim()
            if (!safeUrl.startsWith("https://") && !safeUrl.startsWith("http://")) return null
            return GroundingSource(title = parts[0].ifBlank { safeUrl }, url = safeUrl)
        }
    }
}

data class CoachSettings(
    val highThinkingEnabled: Boolean = true,
    val voiceRepliesEnabled: Boolean = false,
    val speechRate: Float = 0.95f,
    val teacherStyle: TeacherStyle = TeacherStyle.ENCOURAGING,
    val userInterests: String = "",
)

sealed interface DataState<out T> {
    data object Loading : DataState<Nothing>
    data class Success<T>(val data: T) : DataState<T>
    data class Error(val message: String) : DataState<Nothing>
}
