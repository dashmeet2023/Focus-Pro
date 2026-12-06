package com.example.ui

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.auth.attemptAutoSignIn
import com.example.auth.onGoogleSignInClicked
import com.example.auth.signOutUser
import com.example.data.LocalPreviewDataSource
import com.example.data.QuietDeskRepository
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.lock.AllowedAppsProvider
import com.example.lock.FocusLockPermissions
import com.example.lock.FocusLockService
import com.example.lock.FocusLockStore
import com.example.shield.DndShieldController
import com.example.ui.focus.FocusScreen
import com.example.ui.insights.InsightsScreen
import com.example.ui.lock.ExitChallengeDialog
import com.example.ui.lock.HardLockPermissionDialog
import com.example.ui.quiz.RecallQuizDialog
import com.example.ui.rooms.RoomResultsDialog
import com.example.ui.rooms.StudyRoomModalDialog
import com.example.ui.shield.ShieldProfileScreen
import com.example.ui.tasks.TasksScreen
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class QuietDeskTab(
    @StringRes val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String
) {
    FOCUS(R.string.nav_focus, Icons.Rounded.Timer, Icons.Outlined.Timer, "nav_focus"),
    TASKS(R.string.nav_tasks, Icons.Rounded.Checklist, Icons.Outlined.Checklist, "nav_tasks"),
    INSIGHTS(R.string.nav_insights, Icons.Rounded.Insights, Icons.Outlined.Insights, "nav_insights"),
    SHIELD(R.string.nav_shield, Icons.Rounded.Shield, Icons.Outlined.Shield, "nav_shield")
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun QuietDeskRoot() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    LaunchedEffect(Unit) {
        attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = { currentUser = Firebase.auth.currentUser },
            onUnauthenticated = {},
            scope = scope
        )
    }

    val user = currentUser
    val isSignedIn = user != null
    val sessionKey = if (user != null) "auth_${user.uid}" else "local_guest"

    key(sessionKey) {
        AuthenticatedSanctuaryApp(
            isSignedIn = isSignedIn,
            sessionKey = sessionKey,
            currentUserId = user?.uid ?: "local_guest",
            userDisplayName = user?.displayName ?: "Guest Scholar",
            userEmail = user?.email,
            onAuthStateUpdated = { currentUser = Firebase.auth.currentUser }
        )
    }
}

@Composable
private fun AuthenticatedSanctuaryApp(
    isSignedIn: Boolean,
    sessionKey: String,
    currentUserId: String,
    userDisplayName: String,
    userEmail: String?,
    onAuthStateUpdated: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val lockStore = remember(context) { FocusLockStore(context) }
    val snackbarHostState = remember { SnackbarHostState() }
    var isSigningIn by remember { mutableStateOf(false) }

    val viewModel: QuietDeskViewModel = viewModel(
        key = sessionKey,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val dataSource = if (isSignedIn) {
                    val databaseId = app.getString(R.string.firestore_database_id)
                    val db = FirebaseFirestore.getInstance(databaseId)
                    QuietDeskRepository(db)
                } else {
                    LocalPreviewDataSource()
                }
                QuietDeskViewModel(
                    repository = dataSource,
                    currentUserId = currentUserId,
                    initialDisplayName = userDisplayName,
                    lockStore = FocusLockStore(app)
                )
            }
        }
    )

    val timerState by viewModel.timerState.collectAsStateWithLifecycle()
    val exitChallengeState by viewModel.exitChallengeState.collectAsStateWithLifecycle()
    val configuredAllowedApps by viewModel.configuredAllowedApps.collectAsStateWithLifecycle()
    val breakQuizState by viewModel.breakQuizState.collectAsStateWithLifecycle()
    val roomState by viewModel.roomState.collectAsStateWithLifecycle()
    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val tasksState by viewModel.tasksState.collectAsStateWithLifecycle()
    val sessionsState by viewModel.sessionsState.collectAsStateWithLifecycle()
    val parkingLotState by viewModel.parkingLotState.collectAsStateWithLifecycle()
    val quizResultsState by viewModel.quizResultsState.collectAsStateWithLifecycle()

    val resolvedProfile = (profileState as? UiState.Success)?.data
        ?: UserProfile(userId = currentUserId, displayName = userDisplayName)
    val allTasks = (tasksState as? UiState.Success)?.data.orEmpty()
    val activeTasks = remember(allTasks) { allTasks.filter { !it.completed } }
    val unresolvedThoughts = remember(parkingLotState) {
        (parkingLotState as? UiState.Success)?.data?.count { !it.resolved } ?: 0
    }

    var selectedTab by rememberSaveable { mutableStateOf(QuietDeskTab.FOCUS) }
    var hasDndPermission by remember { mutableStateOf(DndShieldController.hasPolicyAccess(context)) }
    var hasUsageAccess by remember { mutableStateOf(FocusLockPermissions.hasUsageStatsAccess(context)) }
    var hasOverlayPermission by remember { mutableStateOf(FocusLockPermissions.hasOverlayPermission(context)) }
    var showLockPermissionDialog by remember { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { /* Service still runs cleanly even if notification permission is declined */ }
    )

    // Hard Focus Lock BackHandler: pressing Back while locked opens the 7-minute exit challenge
    BackHandler(enabled = timerState.hardLockActive) {
        viewModel.requestEarlyExit()
    }

    // Standard BackHandler when NOT locked: secondary tabs return cleanly to Focus screen
    BackHandler(enabled = !timerState.hardLockActive && selectedTab != QuietDeskTab.FOCUS) {
        selectedTab = QuietDeskTab.FOCUS
    }

    val currentTimerState by rememberUpdatedState(timerState)

    // Lifecycle observer: refresh permissions, re-pin if previously accepted, and detect leaving app
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    hasDndPermission = DndShieldController.hasPolicyAccess(context)
                    hasUsageAccess = FocusLockPermissions.hasUsageStatsAccess(context)
                    hasOverlayPermission = FocusLockPermissions.hasOverlayPermission(context)

                    if (currentTimerState.hardLockActive) {
                        val snapshot = lockStore.readLock()
                        if (FocusLockPermissions.isInLockTaskMode(context)) {
                            lockStore.markPinningAccepted()
                            if (snapshot?.temporarilyUnpinnedForAllowedApp == true) {
                                lockStore.setTemporarilyUnpinnedForAllowedApp(false)
                            }
                        } else if (snapshot?.temporarilyUnpinnedForAllowedApp == true) {
                            lockStore.setTemporarilyUnpinnedForAllowedApp(false)
                            runCatching { context.findActivity()?.startLockTask() }
                        } else if (snapshot?.pinningAcceptedOnce == true) {
                            runCatching { context.findActivity()?.startLockTask() }
                        }
                    }
                }
                Lifecycle.Event.ON_STOP -> {
                    if (lockStore.readLock()?.temporarilyUnpinnedForAllowedApp != true) {
                        viewModel.onAppLeftDuringSession()
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (!currentTimerState.hardLockActive) {
                DndShieldController.restoreDnd(context)
            }
        }
    }

    // Desk Mode: keep screen awake while focus timer is actively running
    val shouldKeepAwake = timerState.status == TimerStatus.RUNNING && resolvedProfile.keepScreenOn
    DisposableEffect(shouldKeepAwake) {
        val window = context.findActivity()?.window
        if (shouldKeepAwake) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // Handle one-off shield side effects (DND, Hard Focus Lock, vibration, snackbars)
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is ShieldSideEffect.ActivateDnd -> {
                    if (effect.shouldActivate) {
                        val granted = DndShieldController.hasPolicyAccess(context)
                        hasDndPermission = granted
                        if (granted) {
                            val activated = DndShieldController.enableStudyDnd(context)
                            viewModel.updateDndShieldActive(activated)
                        }
                    }
                }
                ShieldSideEffect.RestoreDnd -> {
                    DndShieldController.restoreDnd(context)
                    viewModel.updateDndShieldActive(false)
                }
                is ShieldSideEffect.EngageLock -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        !FocusLockPermissions.hasPostNotificationsPermission(context)
                    ) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    if (effect.useGuardService) {
                        FocusLockService.start(context)
                    }
                    val activity = context.findActivity()
                    if (activity != null) {
                        runCatching { activity.startLockTask() }
                        // Detect if the user accepted the system screen pinning prompt once
                        scope.launch {
                            delay(700L)
                            if (FocusLockPermissions.isInLockTaskMode(context)) {
                                lockStore.markPinningAccepted()
                            } else {
                                delay(1600L)
                                if (FocusLockPermissions.isInLockTaskMode(context)) {
                                    lockStore.markPinningAccepted()
                                }
                            }
                        }
                    }
                }
                ShieldSideEffect.ReleaseLock -> {
                    FocusLockService.stop(context)
                    val activity = context.findActivity()
                    if (activity != null && FocusLockPermissions.isInLockTaskMode(context)) {
                        runCatching { activity.stopLockTask() }
                    }
                }
                ShieldSideEffect.SessionCompletedFeedback -> {
                    DndShieldController.vibrateGentle(context)
                }
                ShieldSideEffect.StartSyncedRoomTimer -> {
                    selectedTab = QuietDeskTab.FOCUS
                    val usageOk = FocusLockPermissions.hasUsageStatsAccess(context)
                    val overlayOk = FocusLockPermissions.hasOverlayPermission(context)
                    hasUsageAccess = usageOk
                    hasOverlayPermission = overlayOk
                    viewModel.startOrResumeTimer(useGuardServiceForHardLock = usageOk && overlayOk)
                }
                is ShieldSideEffect.ShowMessage -> {
                    snackbarHostState.showSnackbar(effect.message)
                }
            }
        }
    }

    val handleShareRoomCode: (String, Int) -> Unit = { code, focusMinutes ->
        val shareText = context.getString(R.string.rooms_share_message, focusMinutes, code)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, shareText)
        }
        val chooser = Intent.createChooser(
            sendIntent,
            context.getString(R.string.rooms_share_chooser_title)
        )
        runCatching { context.startActivity(chooser) }
    }

    val handleCopyRoomCode: (String) -> Unit = { code ->
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("QuietDesk Room Code", code))
        scope.launch {
            snackbarHostState.showSnackbar(context.getString(R.string.rooms_code_copied))
        }
    }

    val triggerGoogleSignIn = {
        isSigningIn = true
        onGoogleSignInClicked(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = {
                isSigningIn = false
                onAuthStateUpdated()
            },
            onAuthError = { msg ->
                isSigningIn = false
                scope.launch { snackbarHostState.showSnackbar(msg) }
            },
            scope = scope,
            onAuthCancelled = {
                isSigningIn = false
            }
        )
    }

    val openDndSettings = {
        runCatching {
            context.startActivity(DndShieldController.createPolicyAccessIntent())
        }
        Unit
    }

    val handleStartOrResumeClick = {
        val startingFreshStudy = timerState.status == TimerStatus.IDLE &&
            timerState.phase == TimerPhase.STUDY
        if (startingFreshStudy && resolvedProfile.strictFocusEnabled) {
            val usageOk = FocusLockPermissions.hasUsageStatsAccess(context)
            val overlayOk = FocusLockPermissions.hasOverlayPermission(context)
            hasUsageAccess = usageOk
            hasOverlayPermission = overlayOk
            if (!usageOk || !overlayOk) {
                showLockPermissionDialog = true
            } else {
                viewModel.startOrResumeTimer(useGuardServiceForHardLock = true)
            }
        } else {
            viewModel.startOrResumeTimer(useGuardServiceForHardLock = false)
        }
    }

    val handleLaunchAllowedApp: (String) -> Unit = { targetPackage ->
        val snapshot = lockStore.readLock()
        if (timerState.hardLockActive &&
            timerState.hardLockUseGuardService &&
            targetPackage in timerState.lockedAllowedPackages &&
            snapshot?.active == true
        ) {
            val activity = context.findActivity()
            if (activity != null && FocusLockPermissions.isInLockTaskMode(context)) {
                runCatching { activity.stopLockTask() }
            }
            lockStore.setTemporarilyUnpinnedForAllowedApp(true)
            val launched = AllowedAppsProvider.launchAllowedApp(context, targetPackage)
            if (!launched) {
                lockStore.setTemporarilyUnpinnedForAllowedApp(false)
                if (activity != null && snapshot.pinningAcceptedOnce) {
                    runCatching { activity.startLockTask() }
                }
                scope.launch {
                    snackbarHostState.showSnackbar(
                        context.getString(R.string.focus_allowed_app_launch_failed)
                    )
                }
            }
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useNavigationRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        tonalElevation = 2.dp
                    ) {
                        QuietDeskTab.entries.forEach { tab ->
                            val selected = selectedTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { selectedTab = tab },
                                icon = {
                                    TabIconWithBadge(
                                        tab = tab,
                                        selected = selected,
                                        unresolvedThoughts = unresolvedThoughts
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag(tab.tag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavigationRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        QuietDeskTab.entries.forEach { tab ->
                            val selected = selectedTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { selectedTab = tab },
                                icon = {
                                    TabIconWithBadge(
                                        tab = tab,
                                        selected = selected,
                                        unresolvedThoughts = unresolvedThoughts
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag(tab.tag)
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (selectedTab) {
                        QuietDeskTab.FOCUS -> FocusScreen(
                            timerState = timerState,
                            breakQuizState = breakQuizState,
                            roomState = roomState,
                            currentUserId = currentUserId,
                            profile = resolvedProfile,
                            activeTasks = activeTasks,
                            hasDndPermission = hasDndPermission,
                            unresolvedThoughtCount = unresolvedThoughts,
                            onSelectMode = viewModel::selectMode,
                            onCustomMinutesChange = viewModel::setCustomMinutes,
                            onSelectSubject = viewModel::selectSubject,
                            onPinTask = viewModel::pinTask,
                            onStartOrResume = handleStartOrResumeClick,
                            onPause = viewModel::pauseTimer,
                            onFinishEarly = viewModel::requestEarlyExit,
                            onReset = { viewModel.resetTimer() },
                            onSkipBreak = viewModel::skipBreak,
                            onSelectSoundscape = viewModel::selectSoundscape,
                            onVolumeChange = viewModel::setSoundVolume,
                            onParkThought = viewModel::parkThought,
                            onDismissReturnNudge = viewModel::dismissReturnNudge,
                            onOpenDndSettings = openDndSettings,
                            onCompletePinnedTask = viewModel::toggleTaskCompleted,
                            onLaunchAllowedApp = handleLaunchAllowedApp,
                            onBreakQuizInputChange = viewModel::updateBreakQuizInput,
                            onGenerateBreakQuiz = viewModel::generateBreakQuiz,
                            onOpenRooms = viewModel::openRoomsModal,
                            onShareRoomCode = handleShareRoomCode,
                            onLeaveRoom = viewModel::leaveStudyRoom
                        )
                        QuietDeskTab.TASKS -> TasksScreen(
                            tasksState = tasksState,
                            parkingLotState = parkingLotState,
                            pinnedTaskId = timerState.pinnedTaskId,
                            onAddTask = viewModel::addStudyTask,
                            onToggleTask = viewModel::toggleTaskCompleted,
                            onDeleteTask = viewModel::deleteStudyTask,
                            onFocusTask = { task ->
                                viewModel.pinTask(task)
                                selectedTab = QuietDeskTab.FOCUS
                            },
                            onAddThought = viewModel::parkThought,
                            onToggleThought = viewModel::toggleThoughtResolved,
                            onDeleteThought = viewModel::deleteParkedThought,
                            onClearResolvedThoughts = viewModel::clearResolvedThoughts
                        )
                        QuietDeskTab.INSIGHTS -> InsightsScreen(
                            sessionsState = sessionsState,
                            quizResultsState = quizResultsState,
                            profile = resolvedProfile,
                            onDeleteSession = viewModel::deleteSession
                        )
                        QuietDeskTab.SHIELD -> ShieldProfileScreen(
                            isSignedIn = isSignedIn,
                            isSigningIn = isSigningIn,
                            isHardLocked = timerState.hardLockActive,
                            userDisplayName = userDisplayName,
                            userEmail = userEmail,
                            profile = resolvedProfile,
                            hasDndPermission = hasDndPermission,
                            allowedApps = configuredAllowedApps,
                            onOpenDndSettings = openDndSettings,
                            onUpdateAutoDnd = { enabled ->
                                viewModel.updatePreferences(autoDndEnabled = enabled)
                            },
                            onUpdateStrictLock = { enabled ->
                                viewModel.updatePreferences(strictFocusEnabled = enabled)
                            },
                            onUpdateAllowedApps = viewModel::updateConfiguredAllowedApps,
                            onUpdateKeepScreenOn = { enabled ->
                                viewModel.updatePreferences(keepScreenOn = enabled)
                            },
                            onUpdateDailyGoal = { mins ->
                                viewModel.updatePreferences(dailyGoalMinutes = mins)
                            },
                            onUpdateDefaultSoundscape = { sound ->
                                viewModel.updatePreferences(defaultSoundscape = sound)
                            },
                            onSignInWithGoogle = triggerGoogleSignIn,
                            onSignOut = {
                                if (!timerState.hardLockActive) {
                                    viewModel.leaveStudyRoom()
                                    DndShieldController.restoreDnd(context)
                                    viewModel.resetTimer()
                                    signOutUser(credentialManager, scope)
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    if (showLockPermissionDialog) {
        HardLockPermissionDialog(
            hasUsageAccess = hasUsageAccess,
            hasOverlayPermission = hasOverlayPermission,
            onGrantUsageAccess = {
                runCatching { context.startActivity(FocusLockPermissions.createUsageAccessIntent()) }
            },
            onGrantOverlayPermission = {
                runCatching { context.startActivity(FocusLockPermissions.createOverlayPermissionIntent(context)) }
            },
            onStartFullHardLock = {
                showLockPermissionDialog = false
                viewModel.startOrResumeTimer(useGuardServiceForHardLock = true)
            },
            onStartWeakerLock = {
                showLockPermissionDialog = false
                viewModel.startOrResumeTimer(useGuardServiceForHardLock = false)
            },
            onDismiss = { showLockPermissionDialog = false }
        )
    }

    val activeChallengeState = exitChallengeState
    if (timerState.showExitChallenge && activeChallengeState != null) {
        ExitChallengeDialog(
            state = activeChallengeState,
            remainingStudyTimeFormatted = timerState.formattedTime,
            onTickSecond = viewModel::tickExitChallenge,
            onSubmitAnswer = viewModel::submitExitChallengeAnswer,
            onCancelConfirmed = { viewModel.dismissExitChallenge() },
            onChallengePassed = { viewModel.completeExitChallengeAndEnd() }
        )
    }

    val activeQuizState = breakQuizState.status as? BreakQuizStatus.Active
    if (timerState.phase == TimerPhase.BREAK && !timerState.hardLockActive && activeQuizState != null) {
        RecallQuizDialog(
            subject = breakQuizState.subject,
            activeState = activeQuizState,
            onSelectOption = viewModel::selectQuizOption,
            onNextQuestion = viewModel::advanceQuizQuestion,
            onDismiss = viewModel::dismissQuizDialog
        )
    }

    if (roomState.isModalOpen && !timerState.hardLockActive) {
        StudyRoomModalDialog(
            roomState = roomState,
            isSignedIn = isSignedIn,
            isSigningIn = isSigningIn,
            currentUserId = currentUserId,
            onDismiss = viewModel::closeRoomsModal,
            onSignInWithGoogle = triggerGoogleSignIn,
            onCreateRoom = viewModel::createStudyRoom,
            onJoinRoom = viewModel::joinStudyRoom,
            onStartRoom = viewModel::startStudyRoom,
            onLeaveRoom = viewModel::leaveStudyRoom,
            onEndRoom = viewModel::endStudyRoom,
            onShareCode = handleShareRoomCode,
            onCopyCode = handleCopyRoomCode,
            onClearError = viewModel::clearRoomError
        )
    }

    val completedRoom = roomState.activeRoom
    if (roomState.showResultsDialog && completedRoom != null && !timerState.hardLockActive) {
        RoomResultsDialog(
            room = completedRoom,
            members = roomState.members,
            currentUserId = currentUserId,
            onDone = viewModel::dismissRoomResults
        )
    }
}

@Composable
private fun TabIconWithBadge(
    tab: QuietDeskTab,
    selected: Boolean,
    unresolvedThoughts: Int
) {
    val icon = if (selected) tab.selectedIcon else tab.unselectedIcon
    if (tab == QuietDeskTab.TASKS && unresolvedThoughts > 0) {
        BadgedBox(
            badge = {
                Badge(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary
                ) {
                    Text(unresolvedThoughts.coerceAtMost(99).toString())
                }
            }
        ) {
            Icon(imageVector = icon, contentDescription = null)
        }
    } else {
        Icon(imageVector = icon, contentDescription = null)
    }
}
