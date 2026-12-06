package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class QuietDeskRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) : QuietDeskDataSource {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val roomRepo = StudyRoomRepository(db, auth)

    private fun requireUserId(expectedUid: String? = null): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
        if (expectedUid != null && uid != expectedUid) {
            throw IllegalStateException("Signed-in user changed; refusing cross-user write.")
        }
        return uid
    }

    // --- USER PROFILE ---

    override fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = requireUserId(userId)
        val docRef = db.collection("users").document(uid)
        val path = docRef.path
        emitAll(
            docRef.snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            UserProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else {
                        null
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    override suspend fun ensureProfileExists(userId: String, displayName: String): Result<Unit> {
        var docPath = "users/$userId"
        return try {
            val uid = requireUserId(userId)
            val docRef = db.collection("users").document(uid)
            docPath = docRef.path
            val snapshot = docRef.get().await()
            if (!snapshot.exists()) {
                val safeName = displayName.trim().ifEmpty { "Scholar" }.take(80)
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to safeName,
                    "dailyGoalMinutes" to 120L,
                    "autoDndEnabled" to true,
                    "strictFocusEnabled" to true,
                    "keepScreenOn" to true,
                    "defaultSoundscape" to SoundscapeType.BROWN_NOISE.name,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun updateProfilePreferences(
        userId: String,
        dailyGoalMinutes: Int,
        autoDndEnabled: Boolean,
        strictFocusEnabled: Boolean,
        keepScreenOn: Boolean,
        defaultSoundscape: SoundscapeType
    ): Result<Unit> {
        var docPath = "users/$userId"
        return try {
            val uid = requireUserId(userId)
            val boundedGoal = dailyGoalMinutes.coerceIn(10, 720).toLong()
            val docRef = db.collection("users").document(uid)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "dailyGoalMinutes" to boundedGoal,
                    "autoDndEnabled" to autoDndEnabled,
                    "strictFocusEnabled" to strictFocusEnabled,
                    "keepScreenOn" to keepScreenOn,
                    "defaultSoundscape" to defaultSoundscape.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    // --- STUDY TASKS ---

    override fun observeStudyTasks(userId: String): Flow<List<StudyTask>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/tasks"
        emitAll(
            db.collection("users").document(uid).collection("tasks")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        StudyTask::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedWith(
                        compareBy<StudyTask> { it.completed }
                            .thenByDescending { it.createdAt ?: Timestamp(0, 0) }
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    override suspend fun addStudyTask(
        userId: String,
        title: String,
        subject: String,
        priority: TaskPriority,
        estimatedBlocks: Int
    ): Result<Unit> {
        var docPath = "users/$userId/tasks"
        return try {
            val uid = requireUserId(userId)
            val trimmedTitle = title.trim().take(140)
            require(trimmedTitle.isNotEmpty()) { "Task title cannot be empty." }
            val trimmedSubject = subject.trim().ifEmpty { "General Study" }.take(50)
            val blocks = estimatedBlocks.coerceIn(1, 12).toLong()

            val docRef = db.collection("users").document(uid).collection("tasks").document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "title" to trimmedTitle,
                "subject" to trimmedSubject,
                "priority" to priority.name,
                "estimatedBlocks" to blocks,
                "completedBlocks" to 0L,
                "completed" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun toggleTaskCompleted(
        userId: String,
        taskId: String,
        completed: Boolean
    ): Result<Unit> {
        var docPath = "users/$userId/tasks/$taskId"
        return try {
            val uid = requireUserId(userId)
            require(taskId.isNotBlank()) { "Task ID must not be blank." }
            val docRef = db.collection("users").document(uid).collection("tasks").document(taskId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "completed" to completed,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun incrementTaskCompletedBlocks(
        userId: String,
        taskId: String,
        currentBlocks: Long
    ): Result<Unit> {
        var docPath = "users/$userId/tasks/$taskId"
        return try {
            val uid = requireUserId(userId)
            require(taskId.isNotBlank()) { "Task ID must not be blank." }
            val nextBlocks = (currentBlocks + 1L).coerceAtMost(50L)
            val docRef = db.collection("users").document(uid).collection("tasks").document(taskId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "completedBlocks" to nextBlocks,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun deleteStudyTask(userId: String, taskId: String): Result<Unit> {
        var docPath = "users/$userId/tasks/$taskId"
        return try {
            val uid = requireUserId(userId)
            require(taskId.isNotBlank()) { "Task ID must not be blank." }
            val docRef = db.collection("users").document(uid).collection("tasks").document(taskId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    // --- STUDY SESSIONS ---

    override fun observeStudySessions(userId: String): Flow<List<StudySession>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/sessions"
        emitAll(
            db.collection("users").document(uid).collection("sessions")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        StudySession::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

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
        var docPath = "users/$userId/sessions"
        return try {
            val uid = requireUserId(userId)
            val safeSubject = subject.trim().ifEmpty { "General Study" }.take(50)
            val safePlanned = plannedMinutes.coerceIn(1, 240).toLong()
            val safeActual = actualMinutes.coerceIn(1, 240).toLong()
            val safeDistractions = distractionCount.coerceIn(0, 100).toLong()
            val safeTaskTitle = taskTitle?.trim()?.take(140)?.takeIf { it.isNotEmpty() }

            val docRef = db.collection("users").document(uid).collection("sessions").document()
            docPath = docRef.path
            val rawMap: Map<String, Any?> = mapOf(
                "userId" to uid,
                "subject" to safeSubject,
                "mode" to mode.name,
                "plannedMinutes" to safePlanned,
                "actualMinutes" to safeActual,
                "distractionCount" to safeDistractions,
                "completedFull" to completedFull,
                "taskTitle" to safeTaskTitle,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            @Suppress("UNCHECKED_CAST")
            val payload = rawMap.filterValues { it != null } as Map<String, Any>
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun deleteStudySession(userId: String, sessionId: String): Result<Unit> {
        var docPath = "users/$userId/sessions/$sessionId"
        return try {
            val uid = requireUserId(userId)
            require(sessionId.isNotBlank()) { "Session ID must not be blank." }
            val docRef = db.collection("users").document(uid).collection("sessions").document(sessionId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    // --- DISTRACTION PARKING LOT ---

    override fun observeParkedThoughts(userId: String): Flow<List<ParkedThought>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/parking_lot"
        emitAll(
            db.collection("users").document(uid).collection("parking_lot")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ParkedThought::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedWith(
                        compareBy<ParkedThought> { it.resolved }
                            .thenByDescending { it.createdAt ?: Timestamp(0, 0) }
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    override suspend fun addParkedThought(userId: String, content: String): Result<Unit> {
        var docPath = "users/$userId/parking_lot"
        return try {
            val uid = requireUserId(userId)
            val trimmed = content.trim().take(240)
            require(trimmed.isNotEmpty()) { "Parked thought cannot be empty." }
            val docRef = db.collection("users").document(uid).collection("parking_lot").document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "content" to trimmed,
                "resolved" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun toggleThoughtResolved(
        userId: String,
        thoughtId: String,
        resolved: Boolean
    ): Result<Unit> {
        var docPath = "users/$userId/parking_lot/$thoughtId"
        return try {
            val uid = requireUserId(userId)
            require(thoughtId.isNotBlank()) { "Thought ID must not be blank." }
            val docRef = db.collection("users").document(uid).collection("parking_lot").document(thoughtId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "resolved" to resolved,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun deleteParkedThought(userId: String, thoughtId: String): Result<Unit> {
        var docPath = "users/$userId/parking_lot/$thoughtId"
        return try {
            val uid = requireUserId(userId)
            require(thoughtId.isNotBlank()) { "Thought ID must not be blank." }
            val docRef = db.collection("users").document(uid).collection("parking_lot").document(thoughtId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    // --- AI RECALL QUIZ RESULTS ---

    override fun observeQuizResults(userId: String): Flow<List<QuizResult>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/quizResults"
        emitAll(
            db.collection("users").document(uid).collection("quizResults")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        QuizResult::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    override suspend fun saveQuizResult(
        userId: String,
        subject: String,
        score: Int,
        total: Int
    ): Result<Unit> {
        var docPath = "users/$userId/quizResults"
        return try {
            val uid = requireUserId(userId)
            val safeSubject = subject.trim().ifEmpty { "General Study" }.take(50)
            val safeTotal = 5L
            val safeScore = score.coerceIn(0, 5).toLong()

            val docRef = db.collection("users").document(uid).collection("quizResults").document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "subject" to safeSubject,
                "score" to safeScore,
                "total" to safeTotal,
                "createdAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    // --- GROUP STUDY ROOMS ---

    override suspend fun createStudyRoom(
        userId: String,
        displayName: String,
        focusMinutes: Int
    ): Result<StudyRoom> = roomRepo.createStudyRoom(userId, displayName, focusMinutes)

    override suspend fun joinStudyRoom(
        userId: String,
        displayName: String,
        rawCode: String
    ): Result<StudyRoom> = roomRepo.joinStudyRoom(userId, displayName, rawCode)

    override fun observeStudyRoom(code: String): Flow<StudyRoom?> = roomRepo.observeStudyRoom(code)

    override fun observeRoomMembers(code: String): Flow<List<RoomMember>> = roomRepo.observeRoomMembers(code)

    override suspend fun startStudyRoom(userId: String, code: String): Result<Unit> =
        roomRepo.startStudyRoom(userId, code)

    override suspend fun endStudyRoom(userId: String, code: String): Result<Unit> =
        roomRepo.endStudyRoom(userId, code)

    override suspend fun updateRoomMemberState(
        userId: String,
        code: String,
        state: RoomMemberState
    ): Result<Unit> = roomRepo.updateRoomMemberState(userId, code, state)

    override suspend fun sendRoomHeartbeat(userId: String, code: String): Result<Unit> =
        roomRepo.sendRoomHeartbeat(userId, code)

    override suspend fun leaveWaitingRoom(userId: String, code: String): Result<Unit> =
        roomRepo.leaveWaitingRoom(userId, code)

    override fun getRoomServerTimeOffsetMs(): Long = roomRepo.getServerTimeOffsetMs()
}
