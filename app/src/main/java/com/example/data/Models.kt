package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class FocusMode(
    val label: String,
    val focusMinutes: Int,
    val breakMinutes: Int,
    val tagline: String
) {
    POMODORO("Pomodoro", 25, 5, "Classic 25 / 5 rhythm"),
    DEEP_WORK("Deep Work", 50, 10, "Extended flow block"),
    SPRINT("Sprint", 15, 3, "Quick momentum burst"),
    EXAM("Exam Block", 90, 15, "Full test endurance"),
    CUSTOM("Custom", 35, 7, "Tailored study block");

    companion object {
        fun fromRaw(raw: String?): FocusMode =
            entries.firstOrNull { it.name == raw } ?: POMODORO
    }
}

enum class SoundscapeType(val label: String, val subtitle: String) {
    NONE("Silence", "Pure quiet desk"),
    BROWN_NOISE("Brown Noise", "Warm library rumble"),
    SOFT_RAIN("Soft Rain", "Gentle window rain"),
    FOCUS_HUM("Focus Hum", "Calm harmonic drone");

    companion object {
        fun fromRaw(raw: String?): SoundscapeType =
            entries.firstOrNull { it.name == raw } ?: NONE
    }
}

enum class TaskPriority(val label: String) {
    LOW("Low"),
    MEDIUM("Medium"),
    HIGH("High");

    companion object {
        fun fromRaw(raw: String?): TaskPriority =
            entries.firstOrNull { it.name == raw } ?: MEDIUM
    }
}

val DefaultStudySubjects = listOf(
    "Mathematics",
    "Science",
    "Computer Science",
    "Literature",
    "History",
    "Languages",
    "Exam Prep",
    "General Study"
)

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "Scholar",
    val dailyGoalMinutes: Long = 120L,
    val autoDndEnabled: Boolean = true,
    val strictFocusEnabled: Boolean = true,
    val keepScreenOn: Boolean = true,
    val defaultSoundscape: String = SoundscapeType.BROWN_NOISE.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun soundscapeEnum(): SoundscapeType = SoundscapeType.fromRaw(defaultSoundscape)
}

@Keep
@IgnoreExtraProperties
data class StudyTask(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val subject: String = "General Study",
    val priority: String = TaskPriority.MEDIUM.name,
    val estimatedBlocks: Long = 2L,
    val completedBlocks: Long = 0L,
    val completed: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun priorityEnum(): TaskPriority = TaskPriority.fromRaw(priority)
}

@Keep
@IgnoreExtraProperties
data class StudySession(
    @DocumentId val id: String = "",
    val userId: String = "",
    val subject: String = "General Study",
    val mode: String = FocusMode.POMODORO.name,
    val plannedMinutes: Long = 25L,
    val actualMinutes: Long = 25L,
    val distractionCount: Long = 0L,
    val completedFull: Boolean = true,
    val taskTitle: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun modeEnum(): FocusMode = FocusMode.fromRaw(mode)
}

@Keep
@IgnoreExtraProperties
data class ParkedThought(
    @DocumentId val id: String = "",
    val userId: String = "",
    val content: String = "",
    val resolved: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class QuizResult(
    @DocumentId val id: String = "",
    val userId: String = "",
    val subject: String = "General Study",
    val score: Long = 0L,
    val total: Long = 5L,
    @ServerTimestamp val createdAt: Timestamp? = null
)

enum class RoomStatus {
    WAITING,
    RUNNING,
    ENDED;

    companion object {
        fun fromRaw(raw: String?): RoomStatus =
            entries.firstOrNull { it.name == raw } ?: WAITING
    }
}

enum class RoomMemberState {
    WAITING,
    FOCUSING,
    QUIT,
    DONE;

    companion object {
        fun fromRaw(raw: String?): RoomMemberState =
            entries.firstOrNull { it.name == raw } ?: WAITING
    }
}

@Keep
@IgnoreExtraProperties
data class StudyRoom(
    @DocumentId val code: String = "",
    val hostId: String = "",
    val hostName: String = "Host",
    val focusMinutes: Long = 25L,
    val status: String = RoomStatus.WAITING.name,
    val startAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    val memberUids: List<String> = emptyList()
) {
    fun statusEnum(): RoomStatus = RoomStatus.fromRaw(status)
}

@Keep
@IgnoreExtraProperties
data class RoomMember(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "Scholar",
    val state: String = RoomMemberState.WAITING.name,
    @ServerTimestamp val lastSeen: Timestamp? = null,
    @ServerTimestamp val joinedAt: Timestamp? = null
) {
    fun stateEnum(): RoomMemberState = RoomMemberState.fromRaw(state)
}

enum class StudyRoomErrorCode {
    INVALID_CODE,
    NOT_FOUND,
    ROOM_ENDED,
    ROOM_FULL,
    SESSION_EXPIRED,
    OFFLINE,
    AUTH_REQUIRED,
    NOT_HOST,
    UNKNOWN
}

class StudyRoomException(
    val errorCode: StudyRoomErrorCode,
    message: String? = null,
    cause: Throwable? = null
) : Exception(message ?: errorCode.name, cause)
