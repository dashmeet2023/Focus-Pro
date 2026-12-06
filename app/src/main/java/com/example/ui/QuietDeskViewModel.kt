package com.example.ui

import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.DefaultStudySubjects
import com.example.data.FocusMode
import com.example.data.ParkedThought
import com.example.data.QuietDeskDataSource
import com.example.data.SoundscapeType
import com.example.data.StudySession
import com.example.data.StudyTask
import com.example.data.TaskPriority
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.lock.ExitChallengeEngine
import com.example.lock.ExitChallengeState
import com.example.lock.FocusLockSnapshot
import com.example.lock.FocusLockStore
import com.example.shield.FocusAudioEngine
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

enum class TimerPhase { STUDY, BREAK }

enum class TimerStatus { IDLE, RUNNING, PAUSED }

data class TimerUiState(
    val mode: FocusMode = FocusMode.POMODORO,
    val customFocusMinutes: Int = 35,
    val phase: TimerPhase = TimerPhase.STUDY,
    val status: TimerStatus = TimerStatus.IDLE,
    val totalSeconds: Int = FocusMode.POMODORO.focusMinutes * 60,
    val remainingSeconds: Int = FocusMode.POMODORO.focusMinutes * 60,
    val elapsedStudySeconds: Int = 0,
    val selectedSubject: String = DefaultStudySubjects.first(),
    val pinnedTaskId: String? = null,
    val pinnedTaskTitle: String? = null,
    val distractionCount: Int = 0,
    val showReturnNudge: Boolean = false,
    val soundscape: SoundscapeType = SoundscapeType.BROWN_NOISE,
    val soundVolume: Float = 0.55f,
    val dndShieldActive: Boolean = false,
    val hardLockActive: Boolean = false,
    val hardLockUseGuardService: Boolean = false,
    val lockedStrictSnapshot: Boolean = false,
    val showExitChallenge: Boolean = false
) {
    val progress: Float
        get() = if (totalSeconds <= 0) 0f
        else ((totalSeconds - remainingSeconds).toFloat() / totalSeconds.toFloat()).coerceIn(0f, 1f)

    val formattedTime: String
        get() {
            val mins = remainingSeconds / 60
            val secs = remainingSeconds % 60
            return "%02d:%02d".format(mins, secs)
        }

    val plannedFocusMinutes: Int
        get() = if (mode == FocusMode.CUSTOM) customFocusMinutes else mode.focusMinutes
}

sealed interface ShieldSideEffect {
    data class ActivateDnd(val shouldActivate: Boolean) : ShieldSideEffect
    data object RestoreDnd : ShieldSideEffect
    data class EngageLock(val useGuardService: Boolean) : ShieldSideEffect
    data object ReleaseLock : ShieldSideEffect
    data object SessionCompletedFeedback : ShieldSideEffect
    data class ShowMessage(val message: String) : ShieldSideEffect
}

class QuietDeskViewModel(
    private val repository: QuietDeskDataSource,
    private val currentUserId: String,
    initialDisplayName: String,
    private val lockStore: FocusLockStore? = null
) : ViewModel() {

    private val audioEngine = FocusAudioEngine()
    private var timerJob: Job? = null
    private var hasAppliedInitialProfileSoundscape = false

    // Deadline-based monotonic timer tracking (SystemClock.elapsedRealtime)
    private var deadlineElapsedMs: Long = 0L
    private var runSegmentStartElapsedMs: Long = 0L
    private var accumulatedStudyElapsedMs: Long = 0L

    private val _timerState = MutableStateFlow(TimerUiState())
    val timerState: StateFlow<TimerUiState> = _timerState.asStateFlow()

    private val _exitChallengeState = MutableStateFlow<ExitChallengeState?>(null)
    val exitChallengeState: StateFlow<ExitChallengeState?> = _exitChallengeState.asStateFlow()

    private val _effects = Channel<ShieldSideEffect>(Channel.BUFFERED)
    val effects: Flow<ShieldSideEffect> = _effects.receiveAsFlow()

    val profileState: StateFlow<UiState<UserProfile>> = repository.observeUserProfile(currentUserId)
        .map<UserProfile?, UiState<UserProfile>> { profile ->
            val resolved = profile ?: UserProfile(
                id = currentUserId,
                userId = currentUserId,
                displayName = initialDisplayName.ifBlank { "Scholar" }
            )
            if (!hasAppliedInitialProfileSoundscape && profile != null) {
                hasAppliedInitialProfileSoundscape = true
                _timerState.update { current ->
                    if (current.status == TimerStatus.IDLE) {
                        current.copy(soundscape = resolved.soundscapeEnum())
                    } else current
                }
            }
            UiState.Success(resolved)
        }
        .catch { error ->
            val firestoreError = unwrapFirestoreErrorOrThrow(error)
            Log.w(TAG, "Error observing profile", firestoreError)
            emit(UiState.Error(firestoreError.message ?: "Failed to load study profile"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val tasksState: StateFlow<UiState<List<StudyTask>>> = repository.observeStudyTasks(currentUserId)
        .map<List<StudyTask>, UiState<List<StudyTask>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = unwrapFirestoreErrorOrThrow(error)
            Log.w(TAG, "Error observing tasks", firestoreError)
            emit(UiState.Error(firestoreError.message ?: "Failed to load study tasks"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val sessionsState: StateFlow<UiState<List<StudySession>>> = repository.observeStudySessions(currentUserId)
        .map<List<StudySession>, UiState<List<StudySession>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = unwrapFirestoreErrorOrThrow(error)
            Log.w(TAG, "Error observing sessions", firestoreError)
            emit(UiState.Error(firestoreError.message ?: "Failed to load study sessions"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val parkingLotState: StateFlow<UiState<List<ParkedThought>>> = repository.observeParkedThoughts(currentUserId)
        .map<List<ParkedThought>, UiState<List<ParkedThought>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = unwrapFirestoreErrorOrThrow(error)
            Log.w(TAG, "Error observing parking lot", firestoreError)
            emit(UiState.Error(firestoreError.message ?: "Failed to load distraction parking lot"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    init {
        viewModelScope.launch {
            repository.ensureProfileExists(currentUserId, initialDisplayName)
        }
        restorePersistedLockIfNeeded()
    }

    private fun restorePersistedLockIfNeeded() {
        val snapshot = lockStore?.readLock() ?: return
        val remainingMs = snapshot.endTimeWallMillis - System.currentTimeMillis()
        if (remainingMs <= 1000L) {
            lockStore.clear()
            return
        }

        val remainingSec = ((remainingMs + 999L) / 1000L).toInt().coerceAtLeast(1)
        val totalSec = snapshot.totalSeconds.coerceAtLeast(remainingSec)
        val elapsedSec = (totalSec - remainingSec).coerceAtLeast(0)
        val restoredMode = FocusMode.fromRaw(snapshot.modeName)
        val customMins = if (restoredMode == FocusMode.CUSTOM) {
            (totalSec / 60).coerceIn(5, 120)
        } else {
            _timerState.value.customFocusMinutes
        }

        accumulatedStudyElapsedMs = elapsedSec * 1000L

        _timerState.update {
            it.copy(
                mode = restoredMode,
                customFocusMinutes = customMins,
                phase = TimerPhase.STUDY,
                status = TimerStatus.RUNNING,
                totalSeconds = totalSec,
                remainingSeconds = remainingSec,
                elapsedStudySeconds = elapsedSec,
                selectedSubject = snapshot.subject,
                pinnedTaskId = snapshot.pinnedTaskId,
                pinnedTaskTitle = snapshot.pinnedTaskTitle,
                hardLockActive = true,
                hardLockUseGuardService = snapshot.useGuardService,
                lockedStrictSnapshot = true,
                showExitChallenge = false
            )
        }

        startCountdownLoop(remainingMs)
        _effects.trySend(ShieldSideEffect.EngageLock(snapshot.useGuardService))
    }

    private fun unwrapFirestoreErrorOrThrow(error: Throwable): Throwable {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        return firestoreError ?: error
    }

    private fun currentProfileOrDefault(): UserProfile {
        return (profileState.value as? UiState.Success)?.data ?: UserProfile(userId = currentUserId)
    }

    // --- FOCUS TIMER CONTROLS ---

    fun selectMode(mode: FocusMode) {
        if (_timerState.value.status != TimerStatus.IDLE) return
        val minutes = if (mode == FocusMode.CUSTOM) _timerState.value.customFocusMinutes else mode.focusMinutes
        _timerState.update {
            it.copy(
                mode = mode,
                phase = TimerPhase.STUDY,
                totalSeconds = minutes * 60,
                remainingSeconds = minutes * 60,
                elapsedStudySeconds = 0,
                distractionCount = 0,
                showReturnNudge = false
            )
        }
    }

    fun setCustomMinutes(minutes: Int) {
        if (_timerState.value.status != TimerStatus.IDLE) return
        val bounded = minutes.coerceIn(5, 120)
        _timerState.update {
            it.copy(
                mode = FocusMode.CUSTOM,
                customFocusMinutes = bounded,
                phase = TimerPhase.STUDY,
                totalSeconds = bounded * 60,
                remainingSeconds = bounded * 60,
                elapsedStudySeconds = 0
            )
        }
    }

    fun selectSubject(subject: String) {
        if (_timerState.value.hardLockActive) return
        _timerState.update { it.copy(selectedSubject = subject) }
    }

    fun pinTask(task: StudyTask?) {
        if (_timerState.value.hardLockActive) return
        _timerState.update {
            it.copy(
                pinnedTaskId = task?.id,
                pinnedTaskTitle = task?.title,
                selectedSubject = task?.subject ?: it.selectedSubject
            )
        }
    }

    fun selectSoundscape(type: SoundscapeType) {
        _timerState.update { it.copy(soundscape = type) }
        if (_timerState.value.status == TimerStatus.RUNNING && _timerState.value.phase == TimerPhase.STUDY) {
            audioEngine.start(type, _timerState.value.soundVolume)
        } else if (type == SoundscapeType.NONE) {
            audioEngine.stop()
        }
    }

    fun setSoundVolume(volume: Float) {
        val bounded = volume.coerceIn(0.05f, 1.0f)
        _timerState.update { it.copy(soundVolume = bounded) }
        audioEngine.setVolume(bounded)
    }

    fun startOrResumeTimer(useGuardServiceForHardLock: Boolean = true) {
        val current = _timerState.value
        if (current.status == TimerStatus.RUNNING) return

        val profile = currentProfileOrDefault()
        val isStudy = current.phase == TimerPhase.STUDY
        val startingFreshStudy = isStudy && current.status == TimerStatus.IDLE

        // Snapshot strictFocusEnabled at session start so mid-session toggles cannot bypass lock
        val engageHardLock = startingFreshStudy && profile.strictFocusEnabled
        val nextHardLockActive = if (startingFreshStudy) engageHardLock else current.hardLockActive
        val nextStrictSnapshot = if (startingFreshStudy) profile.strictFocusEnabled else current.lockedStrictSnapshot
        val nextUseGuard = if (startingFreshStudy) useGuardServiceForHardLock else current.hardLockUseGuardService

        if (startingFreshStudy) {
            accumulatedStudyElapsedMs = 0L
        }

        val remainingMs = current.remainingSeconds * 1000L

        if (engageHardLock) {
            val endWallMs = System.currentTimeMillis() + remainingMs
            lockStore?.saveLock(
                FocusLockSnapshot(
                    active = true,
                    endTimeWallMillis = endWallMs,
                    totalSeconds = current.totalSeconds,
                    modeName = current.mode.name,
                    subject = current.selectedSubject,
                    pinnedTaskId = current.pinnedTaskId,
                    pinnedTaskTitle = current.pinnedTaskTitle,
                    pinningAcceptedOnce = false,
                    useGuardService = useGuardServiceForHardLock
                )
            )
        }

        _timerState.update {
            it.copy(
                status = TimerStatus.RUNNING,
                showReturnNudge = false,
                hardLockActive = nextHardLockActive,
                hardLockUseGuardService = nextUseGuard,
                lockedStrictSnapshot = nextStrictSnapshot
            )
        }

        if (isStudy) {
            if (current.soundscape != SoundscapeType.NONE) {
                audioEngine.start(current.soundscape, current.soundVolume)
            }
            if (profile.autoDndEnabled) {
                _effects.trySend(ShieldSideEffect.ActivateDnd(true))
            }
            if (engageHardLock) {
                _effects.trySend(ShieldSideEffect.EngageLock(useGuardServiceForHardLock))
            }
        }

        startCountdownLoop(remainingMs)
    }

    private fun startCountdownLoop(remainingMs: Long) {
        val nowElapsed = SystemClock.elapsedRealtime()
        deadlineElapsedMs = nowElapsed + remainingMs
        runSegmentStartElapsedMs = nowElapsed

        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (_timerState.value.status == TimerStatus.RUNNING) {
                val now = SystemClock.elapsedRealtime()
                val remMs = (deadlineElapsedMs - now).coerceAtLeast(0L)
                val remSec = ((remMs + 999L) / 1000L).toInt()

                _timerState.update { state ->
                    if (state.status != TimerStatus.RUNNING) return@update state
                    val elapsedSec = if (state.phase == TimerPhase.STUDY) {
                        val totalElapsedMs = accumulatedStudyElapsedMs + (now - runSegmentStartElapsedMs)
                        (totalElapsedMs / 1000L).toInt().coerceIn(0, state.totalSeconds)
                    } else {
                        state.elapsedStudySeconds
                    }
                    if (state.remainingSeconds == remSec && state.elapsedStudySeconds == elapsedSec) {
                        state
                    } else {
                        state.copy(
                            remainingSeconds = remSec,
                            elapsedStudySeconds = elapsedSec
                        )
                    }
                }

                if (remMs <= 0L) {
                    onTimerNaturallyFinished()
                    break
                }
                delay(250L)
            }
        }
    }

    fun pauseTimer() {
        val current = _timerState.value
        if (current.status != TimerStatus.RUNNING) return
        if (current.hardLockActive) return // Hard lock prohibits pausing

        timerJob?.cancel()
        audioEngine.stop()
        _effects.trySend(ShieldSideEffect.RestoreDnd)

        val now = SystemClock.elapsedRealtime()
        if (current.phase == TimerPhase.STUDY) {
            accumulatedStudyElapsedMs += (now - runSegmentStartElapsedMs).coerceAtLeast(0L)
        }
        val remSec = (((deadlineElapsedMs - now).coerceAtLeast(0L) + 999L) / 1000L).toInt()

        _timerState.update {
            it.copy(
                status = TimerStatus.PAUSED,
                remainingSeconds = remSec,
                dndShieldActive = false
            )
        }
    }

    fun resetTimer(forceUnlock: Boolean = false) {
        if (_timerState.value.hardLockActive && !forceUnlock) return

        timerJob?.cancel()
        audioEngine.stop()
        _effects.trySend(ShieldSideEffect.RestoreDnd)
        if (_timerState.value.hardLockActive || forceUnlock) {
            lockStore?.clear()
            _effects.trySend(ShieldSideEffect.ReleaseLock)
        }

        accumulatedStudyElapsedMs = 0L
        _exitChallengeState.value = null
        val current = _timerState.value
        val studySeconds = current.plannedFocusMinutes * 60
        _timerState.update {
            it.copy(
                phase = TimerPhase.STUDY,
                status = TimerStatus.IDLE,
                totalSeconds = studySeconds,
                remainingSeconds = studySeconds,
                elapsedStudySeconds = 0,
                distractionCount = 0,
                showReturnNudge = false,
                dndShieldActive = false,
                hardLockActive = false,
                hardLockUseGuardService = false,
                lockedStrictSnapshot = false,
                showExitChallenge = false
            )
        }
    }

    fun requestEarlyExit() {
        val current = _timerState.value
        if (current.hardLockActive && current.phase == TimerPhase.STUDY) {
            if (_exitChallengeState.value == null) {
                _exitChallengeState.value = ExitChallengeEngine.createInitialState()
            }
            _timerState.update { it.copy(showExitChallenge = true) }
        } else {
            finishEarlyAndLog(bypassLockCheck = true)
        }
    }

    fun tickExitChallenge() {
        _exitChallengeState.update { state ->
            if (state != null && !state.isTimeGatePassed) {
                ExitChallengeEngine.tickSecond(state)
            } else {
                state
            }
        }
    }

    fun submitExitChallengeAnswer(rawAnswer: String) {
        _exitChallengeState.update { state ->
            if (state != null && !state.isWorkGatePassed) {
                ExitChallengeEngine.submitAnswer(state, rawAnswer)
            } else {
                state
            }
        }
    }

    fun dismissExitChallenge() {
        _exitChallengeState.value = null
        _timerState.update { it.copy(showExitChallenge = false) }
    }

    fun completeExitChallengeAndEnd() {
        _exitChallengeState.value = null
        lockStore?.clear()
        _effects.trySend(ShieldSideEffect.ReleaseLock)
        _timerState.update { it.copy(showExitChallenge = false) }
        finishEarlyAndLog(bypassLockCheck = true, customMessage = "Exit challenge completed — focus lock released.")
    }

    fun finishEarlyAndLog(
        bypassLockCheck: Boolean = false,
        customMessage: String? = null
    ) {
        val current = _timerState.value
        if (current.hardLockActive && !bypassLockCheck) {
            if (_exitChallengeState.value == null) {
                _exitChallengeState.value = ExitChallengeEngine.createInitialState()
            }
            _timerState.update { it.copy(showExitChallenge = true) }
            return
        }

        timerJob?.cancel()
        audioEngine.stop()
        _effects.trySend(ShieldSideEffect.RestoreDnd)
        if (current.hardLockActive) {
            lockStore?.clear()
            _effects.trySend(ShieldSideEffect.ReleaseLock)
        }

        if (current.phase == TimerPhase.STUDY && current.elapsedStudySeconds >= 60) {
            val actualMinutes = (current.elapsedStudySeconds / 60.0).roundToInt().coerceAtLeast(1)
            logCompletedSession(
                state = current,
                actualMinutes = actualMinutes,
                completedFull = false
            )
            _effects.trySend(
                ShieldSideEffect.ShowMessage(
                    customMessage ?: "Logged $actualMinutes min of ${current.selectedSubject}"
                )
            )
        } else if (current.phase == TimerPhase.STUDY) {
            _effects.trySend(
                ShieldSideEffect.ShowMessage(
                    customMessage ?: "Session reset (under 1 min not logged)"
                )
            )
        }
        resetTimer(forceUnlock = true)
    }

    fun skipBreak() {
        resetTimer(forceUnlock = true)
    }

    fun updateDndShieldActive(active: Boolean) {
        _timerState.update { it.copy(dndShieldActive = active) }
    }

    fun onAppLeftDuringSession() {
        val current = _timerState.value
        if (current.status == TimerStatus.RUNNING &&
            current.phase == TimerPhase.STUDY &&
            current.lockedStrictSnapshot
        ) {
            _timerState.update {
                it.copy(
                    distractionCount = (it.distractionCount + 1).coerceAtMost(100),
                    showReturnNudge = true
                )
            }
        }
    }

    fun dismissReturnNudge() {
        _timerState.update { it.copy(showReturnNudge = false) }
    }

    private fun onTimerNaturallyFinished() {
        val current = _timerState.value
        audioEngine.stop()
        audioEngine.playCompletionChime()
        _effects.trySend(ShieldSideEffect.RestoreDnd)
        _effects.trySend(ShieldSideEffect.SessionCompletedFeedback)

        if (current.hardLockActive) {
            lockStore?.clear()
            _effects.trySend(ShieldSideEffect.ReleaseLock)
        }

        accumulatedStudyElapsedMs = 0L
        _exitChallengeState.value = null

        if (current.phase == TimerPhase.STUDY) {
            val loggedMinutes = current.plannedFocusMinutes
            logCompletedSession(
                state = current,
                actualMinutes = loggedMinutes,
                completedFull = true
            )
            // Transition cleanly into Rest Break (never locked during BREAK)
            val breakMinutes = if (current.mode == FocusMode.CUSTOM) {
                (current.customFocusMinutes / 5).coerceIn(3, 15)
            } else {
                current.mode.breakMinutes
            }
            _timerState.update {
                it.copy(
                    phase = TimerPhase.BREAK,
                    status = TimerStatus.IDLE,
                    totalSeconds = breakMinutes * 60,
                    remainingSeconds = breakMinutes * 60,
                    elapsedStudySeconds = 0,
                    distractionCount = 0,
                    showReturnNudge = false,
                    dndShieldActive = false,
                    hardLockActive = false,
                    hardLockUseGuardService = false,
                    lockedStrictSnapshot = false,
                    showExitChallenge = false
                )
            }
            _effects.trySend(
                ShieldSideEffect.ShowMessage("Deep focus complete! $loggedMinutes min logged — enjoy a $breakMinutes min break.")
            )
        } else {
            val studyMinutes = current.plannedFocusMinutes
            _timerState.update {
                it.copy(
                    phase = TimerPhase.STUDY,
                    status = TimerStatus.IDLE,
                    totalSeconds = studyMinutes * 60,
                    remainingSeconds = studyMinutes * 60,
                    elapsedStudySeconds = 0,
                    dndShieldActive = false,
                    hardLockActive = false,
                    hardLockUseGuardService = false,
                    lockedStrictSnapshot = false,
                    showExitChallenge = false
                )
            }
            _effects.trySend(ShieldSideEffect.ShowMessage("Break finished — ready for your next focus block."))
        }
    }

    private fun logCompletedSession(
        state: TimerUiState,
        actualMinutes: Int,
        completedFull: Boolean
    ) {
        viewModelScope.launch {
            val result = repository.logStudySession(
                userId = currentUserId,
                subject = state.selectedSubject,
                mode = state.mode,
                plannedMinutes = state.plannedFocusMinutes,
                actualMinutes = actualMinutes,
                distractionCount = state.distractionCount,
                completedFull = completedFull,
                taskTitle = state.pinnedTaskTitle
            )
            if (result.isFailure) {
                _effects.trySend(ShieldSideEffect.ShowMessage("Could not sync study session."))
            }

            val taskId = state.pinnedTaskId
            if (taskId != null && completedFull) {
                val tasks = (tasksState.value as? UiState.Success)?.data.orEmpty()
                val match = tasks.firstOrNull { it.id == taskId }
                if (match != null) {
                    repository.incrementTaskCompletedBlocks(
                        userId = currentUserId,
                        taskId = match.id,
                        currentBlocks = match.completedBlocks
                    )
                }
            }
        }
    }

    // --- STUDY TASKS MUTATIONS ---

    fun addStudyTask(
        title: String,
        subject: String,
        priority: TaskPriority,
        estimatedBlocks: Int
    ) {
        viewModelScope.launch {
            val result = repository.addStudyTask(
                userId = currentUserId,
                title = title,
                subject = subject,
                priority = priority,
                estimatedBlocks = estimatedBlocks
            )
            if (result.isFailure) {
                _effects.trySend(ShieldSideEffect.ShowMessage("Failed to save study goal."))
            }
        }
    }

    fun toggleTaskCompleted(task: StudyTask) {
        viewModelScope.launch {
            val nextCompleted = !task.completed
            val result = repository.toggleTaskCompleted(currentUserId, task.id, nextCompleted)
            if (result.isFailure) {
                _effects.trySend(ShieldSideEffect.ShowMessage("Could not update task."))
            } else if (nextCompleted && _timerState.value.pinnedTaskId == task.id && !_timerState.value.hardLockActive) {
                pinTask(null)
            }
        }
    }

    fun deleteStudyTask(task: StudyTask) {
        viewModelScope.launch {
            if (_timerState.value.pinnedTaskId == task.id && !_timerState.value.hardLockActive) {
                pinTask(null)
            }
            val result = repository.deleteStudyTask(currentUserId, task.id)
            if (result.isFailure) {
                _effects.trySend(ShieldSideEffect.ShowMessage("Could not delete task."))
            }
        }
    }

    // --- DISTRACTION PARKING LOT MUTATIONS ---

    fun parkThought(content: String) {
        if (content.isBlank()) return
        viewModelScope.launch {
            val result = repository.addParkedThought(currentUserId, content)
            if (result.isSuccess) {
                _effects.trySend(ShieldSideEffect.ShowMessage("Thought parked — back to studying!"))
            } else {
                _effects.trySend(ShieldSideEffect.ShowMessage("Could not save parked thought."))
            }
        }
    }

    fun toggleThoughtResolved(thought: ParkedThought) {
        viewModelScope.launch {
            val result = repository.toggleThoughtResolved(currentUserId, thought.id, !thought.resolved)
            if (result.isFailure) {
                _effects.trySend(ShieldSideEffect.ShowMessage("Could not update thought."))
            }
        }
    }

    fun deleteParkedThought(thought: ParkedThought) {
        viewModelScope.launch {
            val result = repository.deleteParkedThought(currentUserId, thought.id)
            if (result.isFailure) {
                _effects.trySend(ShieldSideEffect.ShowMessage("Could not delete thought."))
            }
        }
    }

    fun clearResolvedThoughts() {
        val resolved = (parkingLotState.value as? UiState.Success)?.data
            ?.filter { it.resolved }
            .orEmpty()
        if (resolved.isEmpty()) return
        viewModelScope.launch {
            resolved.forEach { thought ->
                repository.deleteParkedThought(currentUserId, thought.id)
            }
            _effects.trySend(ShieldSideEffect.ShowMessage("Cleared ${resolved.size} handled thoughts"))
        }
    }

    // --- SESSIONS & PREFERENCES ---

    fun deleteSession(session: StudySession) {
        viewModelScope.launch {
            val result = repository.deleteStudySession(currentUserId, session.id)
            if (result.isFailure) {
                _effects.trySend(ShieldSideEffect.ShowMessage("Could not delete session."))
            }
        }
    }

    fun updatePreferences(
        dailyGoalMinutes: Int? = null,
        autoDndEnabled: Boolean? = null,
        strictFocusEnabled: Boolean? = null,
        keepScreenOn: Boolean? = null,
        defaultSoundscape: SoundscapeType? = null
    ) {
        val current = currentProfileOrDefault()
        val nextGoal = dailyGoalMinutes ?: current.dailyGoalMinutes.toInt()
        val nextDnd = autoDndEnabled ?: current.autoDndEnabled
        // Freeze strictFocusEnabled while Hard Lock is active
        val nextStrict = if (_timerState.value.hardLockActive) {
            current.strictFocusEnabled
        } else {
            strictFocusEnabled ?: current.strictFocusEnabled
        }
        val nextKeep = keepScreenOn ?: current.keepScreenOn
        val nextSound = defaultSoundscape ?: current.soundscapeEnum()

        if (defaultSoundscape != null && _timerState.value.status == TimerStatus.IDLE) {
            _timerState.update { it.copy(soundscape = defaultSoundscape) }
        }

        viewModelScope.launch {
            val result = repository.updateProfilePreferences(
                userId = currentUserId,
                dailyGoalMinutes = nextGoal,
                autoDndEnabled = nextDnd,
                strictFocusEnabled = nextStrict,
                keepScreenOn = nextKeep,
                defaultSoundscape = nextSound
            )
            if (result.isFailure) {
                _effects.trySend(ShieldSideEffect.ShowMessage("Could not save shield preferences."))
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        timerJob?.cancel()
        audioEngine.release()
    }

    private companion object {
        const val TAG = "QuietDeskVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
