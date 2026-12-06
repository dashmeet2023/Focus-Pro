package com.example.data

import com.google.firebase.Timestamp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID

interface QuietDeskDataSource {
    fun observeUserProfile(userId: String): Flow<UserProfile?>
    suspend fun ensureProfileExists(userId: String, displayName: String): Result<Unit>
    suspend fun updateProfilePreferences(
        userId: String,
        dailyGoalMinutes: Int,
        autoDndEnabled: Boolean,
        strictFocusEnabled: Boolean,
        keepScreenOn: Boolean,
        defaultSoundscape: SoundscapeType
    ): Result<Unit>

    fun observeStudyTasks(userId: String): Flow<List<StudyTask>>
    suspend fun addStudyTask(
        userId: String,
        title: String,
        subject: String,
        priority: TaskPriority,
        estimatedBlocks: Int
    ): Result<Unit>
    suspend fun toggleTaskCompleted(userId: String, taskId: String, completed: Boolean): Result<Unit>
    suspend fun incrementTaskCompletedBlocks(userId: String, taskId: String, currentBlocks: Long): Result<Unit>
    suspend fun deleteStudyTask(userId: String, taskId: String): Result<Unit>

    fun observeStudySessions(userId: String): Flow<List<StudySession>>
    suspend fun logStudySession(
        userId: String,
        subject: String,
        mode: FocusMode,
        plannedMinutes: Int,
        actualMinutes: Int,
        distractionCount: Int,
        completedFull: Boolean,
        taskTitle: String?
    ): Result<Unit>
    suspend fun deleteStudySession(userId: String, sessionId: String): Result<Unit>

    fun observeParkedThoughts(userId: String): Flow<List<ParkedThought>>
    suspend fun addParkedThought(userId: String, content: String): Result<Unit>
    suspend fun toggleThoughtResolved(userId: String, thoughtId: String, resolved: Boolean): Result<Unit>
    suspend fun deleteParkedThought(userId: String, thoughtId: String): Result<Unit>
}

/**
 * Purely local in-memory data source used when exploring QuietDesk without signing in.
 * Never touches Firebase Firestore or network resources.
 */
class LocalPreviewDataSource : QuietDeskDataSource {
    private val profileFlow = MutableStateFlow<UserProfile?>(
        UserProfile(
            id = "local_guest",
            userId = "local_guest",
            displayName = "Guest Scholar",
            dailyGoalMinutes = 120L,
            autoDndEnabled = true,
            strictFocusEnabled = true,
            keepScreenOn = true,
            defaultSoundscape = SoundscapeType.BROWN_NOISE.name,
            createdAt = Timestamp.now(),
            updatedAt = Timestamp.now()
        )
    )
    private val tasksFlow = MutableStateFlow<List<StudyTask>>(emptyList())
    private val sessionsFlow = MutableStateFlow<List<StudySession>>(emptyList())
    private val thoughtsFlow = MutableStateFlow<List<ParkedThought>>(emptyList())

    override fun observeUserProfile(userId: String): Flow<UserProfile?> = profileFlow.asStateFlow()

    override suspend fun ensureProfileExists(userId: String, displayName: String): Result<Unit> {
        return Result.success(Unit)
    }

    override suspend fun updateProfilePreferences(
        userId: String,
        dailyGoalMinutes: Int,
        autoDndEnabled: Boolean,
        strictFocusEnabled: Boolean,
        keepScreenOn: Boolean,
        defaultSoundscape: SoundscapeType
    ): Result<Unit> {
        profileFlow.update { current ->
            (current ?: UserProfile(id = userId, userId = userId)).copy(
                dailyGoalMinutes = dailyGoalMinutes.coerceIn(10, 720).toLong(),
                autoDndEnabled = autoDndEnabled,
                strictFocusEnabled = strictFocusEnabled,
                keepScreenOn = keepScreenOn,
                defaultSoundscape = defaultSoundscape.name,
                updatedAt = Timestamp.now()
            )
        }
        return Result.success(Unit)
    }

    override fun observeStudyTasks(userId: String): Flow<List<StudyTask>> = tasksFlow.asStateFlow()

    override suspend fun addStudyTask(
        userId: String,
        title: String,
        subject: String,
        priority: TaskPriority,
        estimatedBlocks: Int
    ): Result<Unit> {
        val trimmed = title.trim().take(140)
        if (trimmed.isEmpty()) return Result.failure(IllegalArgumentException("Title cannot be empty"))
        val now = Timestamp.now()
        val task = StudyTask(
            id = UUID.randomUUID().toString(),
            userId = userId,
            title = trimmed,
            subject = subject.trim().ifEmpty { "General Study" }.take(50),
            priority = priority.name,
            estimatedBlocks = estimatedBlocks.coerceIn(1, 12).toLong(),
            completedBlocks = 0L,
            completed = false,
            createdAt = now,
            updatedAt = now
        )
        tasksFlow.update { list ->
            (listOf(task) + list).sortedBy { it.completed }
        }
        return Result.success(Unit)
    }

    override suspend fun toggleTaskCompleted(
        userId: String,
        taskId: String,
        completed: Boolean
    ): Result<Unit> {
        tasksFlow.update { list ->
            list.map { if (it.id == taskId) it.copy(completed = completed, updatedAt = Timestamp.now()) else it }
                .sortedBy { it.completed }
        }
        return Result.success(Unit)
    }

    override suspend fun incrementTaskCompletedBlocks(
        userId: String,
        taskId: String,
        currentBlocks: Long
    ): Result<Unit> {
        tasksFlow.update { list ->
            list.map {
                if (it.id == taskId) {
                    it.copy(
                        completedBlocks = (currentBlocks + 1L).coerceAtMost(50L),
                        updatedAt = Timestamp.now()
                    )
                } else it
            }
        }
        return Result.success(Unit)
    }

    override suspend fun deleteStudyTask(userId: String, taskId: String): Result<Unit> {
        tasksFlow.update { list -> list.filterNot { it.id == taskId } }
        return Result.success(Unit)
    }

    override fun observeStudySessions(userId: String): Flow<List<StudySession>> = sessionsFlow.asStateFlow()

    override suspend fun logStudySession(
        userId: String,
        subject: String,
        mode: FocusMode,
        plannedMinutes: Int,
        actualMinutes: Int,
        distractionCount: Int,
        completedFull: Boolean,
        taskTitle: String?
    ): Result<Unit> {
        val now = Timestamp.now()
        val session = StudySession(
            id = UUID.randomUUID().toString(),
            userId = userId,
            subject = subject.trim().ifEmpty { "General Study" }.take(50),
            mode = mode.name,
            plannedMinutes = plannedMinutes.coerceIn(1, 240).toLong(),
            actualMinutes = actualMinutes.coerceIn(1, 240).toLong(),
            distractionCount = distractionCount.coerceIn(0, 100).toLong(),
            completedFull = completedFull,
            taskTitle = taskTitle?.trim()?.take(140)?.takeIf { it.isNotEmpty() },
            createdAt = now,
            updatedAt = now
        )
        sessionsFlow.update { list -> listOf(session) + list }
        return Result.success(Unit)
    }

    override suspend fun deleteStudySession(userId: String, sessionId: String): Result<Unit> {
        sessionsFlow.update { list -> list.filterNot { it.id == sessionId } }
        return Result.success(Unit)
    }

    override fun observeParkedThoughts(userId: String): Flow<List<ParkedThought>> = thoughtsFlow.asStateFlow()

    override suspend fun addParkedThought(userId: String, content: String): Result<Unit> {
        val trimmed = content.trim().take(240)
        if (trimmed.isEmpty()) return Result.failure(IllegalArgumentException("Thought cannot be empty"))
        val now = Timestamp.now()
        val thought = ParkedThought(
            id = UUID.randomUUID().toString(),
            userId = userId,
            content = trimmed,
            resolved = false,
            createdAt = now,
            updatedAt = now
        )
        thoughtsFlow.update { list ->
            (listOf(thought) + list).sortedBy { it.resolved }
        }
        return Result.success(Unit)
    }

    override suspend fun toggleThoughtResolved(
        userId: String,
        thoughtId: String,
        resolved: Boolean
    ): Result<Unit> {
        thoughtsFlow.update { list ->
            list.map { if (it.id == thoughtId) it.copy(resolved = resolved, updatedAt = Timestamp.now()) else it }
                .sortedBy { it.resolved }
        }
        return Result.success(Unit)
    }

    override suspend fun deleteParkedThought(userId: String, thoughtId: String): Result<Unit> {
        thoughtsFlow.update { list -> list.filterNot { it.id == thoughtId } }
        return Result.success(Unit)
    }
}
