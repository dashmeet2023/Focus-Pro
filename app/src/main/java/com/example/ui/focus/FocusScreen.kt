package com.example.ui.focus

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.DefaultStudySubjects
import com.example.data.FocusMode
import com.example.data.RoomStatus
import com.example.data.SoundscapeType
import com.example.data.StudyTask
import com.example.data.UserProfile
import com.example.lock.AllowedAppsProvider
import com.example.lock.InstalledAppInfo
import com.example.ui.BreakQuizStatus
import com.example.ui.BreakQuizUiState
import com.example.ui.StudyRoomUiState
import com.example.ui.TimerPhase
import com.example.ui.TimerStatus
import com.example.ui.TimerUiState
import com.example.ui.rooms.LiveRoomSessionPanel
import com.example.ui.rooms.StudyWithFriendsEntryCard
import com.example.ui.shield.AppIconBadge
import com.example.ui.theme.JetBrainsMonoFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FocusScreen(
    timerState: TimerUiState,
    breakQuizState: BreakQuizUiState,
    roomState: StudyRoomUiState,
    currentUserId: String,
    profile: UserProfile,
    activeTasks: List<StudyTask>,
    hasDndPermission: Boolean,
    unresolvedThoughtCount: Int,
    onSelectMode: (FocusMode) -> Unit,
    onCustomMinutesChange: (Int) -> Unit,
    onSelectSubject: (String) -> Unit,
    onPinTask: (StudyTask?) -> Unit,
    onStartOrResume: () -> Unit,
    onPause: () -> Unit,
    onFinishEarly: () -> Unit,
    onReset: () -> Unit,
    onSkipBreak: () -> Unit,
    onSelectSoundscape: (SoundscapeType) -> Unit,
    onVolumeChange: (Float) -> Unit,
    onParkThought: (String) -> Unit,
    onDismissReturnNudge: () -> Unit,
    onOpenDndSettings: () -> Unit,
    onCompletePinnedTask: (StudyTask) -> Unit,
    onLaunchAllowedApp: (String) -> Unit,
    onBreakQuizInputChange: (String) -> Unit,
    onGenerateBreakQuiz: () -> Unit,
    onOpenRooms: () -> Unit,
    onShareRoomCode: (code: String, focusMinutes: Int) -> Unit,
    onLeaveRoom: () -> Unit
) {
    val context = LocalContext.current
    var showParkDialog by remember { mutableStateOf(false) }
    var showSoundSheet by remember { mutableStateOf(false) }
    var showTaskSheet by remember { mutableStateOf(false) }

    val isRunning = timerState.status == TimerStatus.RUNNING
    val isPaused = timerState.status == TimerStatus.PAUSED
    val isStudyPhase = timerState.phase == TimerPhase.STUDY
    val pinnedTask = remember(activeTasks, timerState.pinnedTaskId) {
        activeTasks.firstOrNull { it.id == timerState.pinnedTaskId }
    }

    val showAllowedAppsRow = timerState.hardLockActive &&
        timerState.hardLockUseGuardService &&
        timerState.lockedAllowedPackages.isNotEmpty()

    val resolvedAllowedApps by produceState<List<InstalledAppInfo>>(
        initialValue = emptyList(),
        key1 = showAllowedAppsRow,
        key2 = timerState.lockedAllowedPackages
    ) {
        value = if (showAllowedAppsRow) {
            withContext(Dispatchers.IO) {
                AllowedAppsProvider.resolveAllowedApps(context, timerState.lockedAllowedPackages)
            }
        } else {
            emptyList()
        }
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 620.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Top Shield Status Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = when {
                            timerState.hardLockActive -> stringResource(R.string.focus_hard_lock_subtitle)
                            isRunning && isStudyPhase -> "Sanctuary Shield Engaged"
                            !isStudyPhase -> "Step away and recharge"
                            else -> "Calm focus, zero clutter"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // DND Status Pill
                Surface(
                    shape = RoundedCornerShape(50),
                    color = when {
                        timerState.dndShieldActive -> MaterialTheme.colorScheme.primary
                        hasDndPermission && profile.autoDndEnabled -> MaterialTheme.colorScheme.primaryContainer
                        else -> MaterialTheme.colorScheme.secondaryContainer
                    },
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable {
                            if (!hasDndPermission) onOpenDndSettings()
                        }
                        .testTag("dnd_status_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DoNotDisturbOn,
                            contentDescription = null,
                            tint = when {
                                timerState.dndShieldActive -> MaterialTheme.colorScheme.onPrimary
                                hasDndPermission && profile.autoDndEnabled -> MaterialTheme.colorScheme.onPrimaryContainer
                                else -> MaterialTheme.colorScheme.onSecondaryContainer
                            },
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = when {
                                timerState.dndShieldActive -> stringResource(R.string.focus_dnd_active)
                                hasDndPermission -> stringResource(R.string.focus_dnd_ready)
                                else -> stringResource(R.string.focus_dnd_setup)
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = when {
                                timerState.dndShieldActive -> MaterialTheme.colorScheme.onPrimary
                                hasDndPermission && profile.autoDndEnabled -> MaterialTheme.colorScheme.onPrimaryContainer
                                else -> MaterialTheme.colorScheme.onSecondaryContainer
                            }
                        )
                    }
                }
            }

            // Distraction Slip Accountability Nudge
            AnimatedVisibility(
                visible = timerState.showReturnNudge,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Distraction Logged (${timerState.distractionCount})",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                text = stringResource(R.string.focus_distraction_return_banner),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                        IconButton(
                            onClick = onDismissReturnNudge,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.focus_dismiss),
                                tint = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }
            }

            // Active Pinned Task Banner
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                tonalElevation = 1.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
                    .clip(RoundedCornerShape(20.dp))
                    .clickable(enabled = !isRunning) { showTaskSheet = true }
                    .testTag("pinned_task_card")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = if (pinnedTask != null) Icons.Rounded.CheckCircle else Icons.Outlined.BookmarkBorder,
                        contentDescription = null,
                        tint = if (pinnedTask != null) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (pinnedTask != null) {
                                "${stringResource(R.string.focus_pinned_task_label)} · ${pinnedTask.subject}"
                            } else {
                                stringResource(R.string.focus_pinned_task_label)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = pinnedTask?.title ?: stringResource(R.string.focus_choose_task),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (pinnedTask != null) {
                        TextButton(
                            onClick = { onCompletePinnedTask(pinnedTask) },
                            modifier = Modifier.testTag("complete_pinned_task_button")
                        ) {
                            Text("Done")
                        }
                    }
                }
            }

            // Botanical Sanctuary Timer Dial
            SanctuaryTimerDial(
                timerState = timerState,
                strictLockEnabled = profile.strictFocusEnabled
            )

            // Primary Action Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                when (timerState.status) {
                    TimerStatus.IDLE -> {
                        Button(
                            onClick = onStartOrResume,
                            shape = RoundedCornerShape(20.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isStudyPhase) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                                contentColor = if (isStudyPhase) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondary
                            ),
                            contentPadding = PaddingValues(horizontal = 28.dp, vertical = 16.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(56.dp)
                                .testTag("start_focus_button")
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (isStudyPhase) stringResource(R.string.focus_start) else stringResource(R.string.focus_start_break),
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        if (!isStudyPhase) {
                            OutlinedButton(
                                onClick = onSkipBreak,
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier
                                    .height(56.dp)
                                    .testTag("skip_break_button")
                            ) {
                                Icon(Icons.Rounded.SkipNext, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.focus_skip_break))
                            }
                        }
                    }
                    TimerStatus.RUNNING -> {
                        if (timerState.hardLockActive) {
                            OutlinedButton(
                                onClick = onFinishEarly,
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(56.dp)
                                    .testTag("finish_early_button")
                            ) {
                                Icon(Icons.Rounded.Lock, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.focus_finish_log),
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                        } else {
                            FilledTonalButton(
                                onClick = onPause,
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(56.dp)
                                    .testTag("pause_focus_button")
                            ) {
                                Icon(Icons.Rounded.Pause, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.focus_pause), style = MaterialTheme.typography.titleMedium)
                            }
                            OutlinedButton(
                                onClick = onFinishEarly,
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier
                                    .height(56.dp)
                                    .testTag("finish_early_button")
                            ) {
                                Icon(Icons.Rounded.Stop, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (isStudyPhase) stringResource(R.string.focus_finish_log) else stringResource(R.string.focus_skip_break)
                                )
                            }
                        }
                    }
                    TimerStatus.PAUSED -> {
                        Button(
                            onClick = onStartOrResume,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(56.dp)
                                .testTag("resume_focus_button")
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.focus_resume), style = MaterialTheme.typography.titleMedium)
                        }
                        OutlinedButton(
                            onClick = onFinishEarly,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier
                                .height(56.dp)
                                .testTag("finish_log_paused_button")
                        ) {
                            Text(stringResource(R.string.focus_finish_log))
                        }
                        IconButton(
                            onClick = onReset,
                            modifier = Modifier
                                .size(52.dp)
                                .testTag("reset_timer_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = stringResource(R.string.focus_reset)
                            )
                        }
                    }
                }
            }

            // Group Study Rooms: "Study with friends" entry / waiting lobby banner when idle
            AnimatedVisibility(
                visible = timerState.status == TimerStatus.IDLE && isStudyPhase && !roomState.isRoomRunning,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                StudyWithFriendsEntryCard(
                    roomState = roomState,
                    onOpenRooms = onOpenRooms
                )
            }

            // Live Group Study Panel (shown during active synced group session, even while locked)
            val activeRunningRoom = roomState.activeRoom?.takeIf { it.statusEnum() == RoomStatus.RUNNING }
            AnimatedVisibility(
                visible = activeRunningRoom != null,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                if (activeRunningRoom != null) {
                    LiveRoomSessionPanel(
                        room = activeRunningRoom,
                        members = roomState.members,
                        currentUserId = currentUserId,
                        clockNowMillis = roomState.clockNowMillis,
                        connectionWarning = roomState.connectionWarning,
                        canLeavePanel = !timerState.hardLockActive && timerState.status != TimerStatus.RUNNING,
                        showShareButton = !timerState.hardLockActive,
                        onShareCode = onShareRoomCode,
                        onLeaveRoom = onLeaveRoom
                    )
                }
            }

            // Optional AI Recall Quiz Card (shown ONLY during BREAK phase, never during STUDY/locked)
            AnimatedVisibility(
                visible = !isStudyPhase && !timerState.hardLockActive,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                BreakRecallQuizCard(
                    breakQuizState = breakQuizState,
                    onInputChange = onBreakQuizInputChange,
                    onGenerate = onGenerateBreakQuiz
                )
            }

            // Allowed Apps Quick-Launch Row (shown only while Hard Lock + Guard Service are active)
            AnimatedVisibility(
                visible = showAllowedAppsRow && resolvedAllowedApps.isNotEmpty(),
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
                        .testTag("focus_allowed_apps_card")
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column {
                            Text(
                                text = stringResource(R.string.focus_allowed_apps_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.focus_allowed_apps_hint),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            resolvedAllowedApps.forEach { app ->
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier
                                        .width(68.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { onLaunchAllowedApp(app.packageName) }
                                        .padding(vertical = 6.dp, horizontal = 4.dp)
                                        .testTag("focus_allowed_app_${app.packageName}")
                                ) {
                                    AppIconBadge(app = app, sizeDp = 44)
                                    Text(
                                        text = app.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Quick Tools Row: Ambient Soundscape + Distraction Parking Lot
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier
                        .weight(1f)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { showSoundSheet = true }
                        .testTag("soundscape_selector_card")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = if (timerState.soundscape == SoundscapeType.NONE) Icons.Rounded.VolumeOff else Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Ambience",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = timerState.soundscape.label,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { showParkDialog = true }
                        .testTag("park_distraction_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.EditNote,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Park Thought",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1
                            )
                            Text(
                                text = if (unresolvedThoughtCount == 0) "Clear mind" else "$unresolvedThoughtCount parked",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                            )
                        }
                    }
                }
            }

            // Preset & Subject Controls (gracefully hidden during active focus to keep desk uncluttered!)
            AnimatedVisibility(
                visible = timerState.status == TimerStatus.IDLE && isStudyPhase,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Study Mode Presets
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Study Rhythm",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FocusMode.entries.forEach { mode ->
                                val selected = timerState.mode == mode
                                FilterChip(
                                    selected = selected,
                                    onClick = { onSelectMode(mode) },
                                    label = {
                                        val mins = if (mode == FocusMode.CUSTOM) timerState.customFocusMinutes else mode.focusMinutes
                                        Text("${mode.label} · ${mins}m")
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    ),
                                    modifier = Modifier.testTag("mode_chip_${mode.name.lowercase()}")
                                )
                            }
                        }
                    }

                    // Custom duration slider when Custom mode is selected
                    AnimatedVisibility(visible = timerState.mode == FocusMode.CUSTOM) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = stringResource(R.string.focus_custom_minutes),
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        text = "${timerState.customFocusMinutes} min",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Slider(
                                    value = timerState.customFocusMinutes.toFloat(),
                                    onValueChange = { onCustomMinutesChange((it / 5f).toInt() * 5) },
                                    valueRange = 5f..120f,
                                    steps = 22,
                                    colors = SliderDefaults.colors(
                                        thumbColor = MaterialTheme.colorScheme.primary,
                                        activeTrackColor = MaterialTheme.colorScheme.primary
                                    )
                                )
                            }
                        }
                    }

                    // Subject Selector
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.focus_subject_label),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            DefaultStudySubjects.forEach { subject ->
                                val selected = timerState.selectedSubject == subject
                                FilterChip(
                                    selected = selected,
                                    onClick = { onSelectSubject(subject) },
                                    label = { Text(subject) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                                    ),
                                    modifier = Modifier.testTag("subject_chip_${subject.lowercase().replace(" ", "_")}")
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }

    // Quick Park Distraction Thought Dialog
    if (showParkDialog) {
        var thoughtText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showParkDialog = false },
            title = {
                Text(
                    text = stringResource(R.string.focus_park_dialog_title),
                    style = MaterialTheme.typography.headlineSmall
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = stringResource(R.string.focus_park_dialog_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = thoughtText,
                        onValueChange = { if (it.length <= 240) thoughtText = it },
                        placeholder = { Text(stringResource(R.string.parking_input_placeholder)) },
                        singleLine = false,
                        maxLines = 3,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("park_thought_dialog_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (thoughtText.isNotBlank()) {
                            onParkThought(thoughtText)
                            showParkDialog = false
                        }
                    },
                    enabled = thoughtText.isNotBlank(),
                    modifier = Modifier.testTag("park_thought_save_button")
                ) {
                    Text(stringResource(R.string.focus_park_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showParkDialog = false }) {
                    Text(stringResource(R.string.focus_cancel))
                }
            }
        )
    }

    // Ambient Soundscape Bottom Sheet
    if (showSoundSheet) {
        ModalBottomSheet(onDismissRequest = { showSoundSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = stringResource(R.string.focus_soundscape_title),
                    style = MaterialTheme.typography.headlineSmall
                )
                SoundscapeType.entries.forEach { sound ->
                    val selected = timerState.soundscape == sound
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onSelectSoundscape(sound) }
                            .testTag("soundscape_option_${sound.name.lowercase()}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(
                                    text = sound.label,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = sound.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }

                if (timerState.soundscape != SoundscapeType.NONE) {
                    Column(modifier = Modifier.padding(top = 6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(R.string.focus_soundscape_volume),
                                style = MaterialTheme.typography.labelLarge
                            )
                            Text(
                                text = "${(timerState.soundVolume * 100).toInt()}%",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Slider(
                            value = timerState.soundVolume,
                            onValueChange = onVolumeChange,
                            valueRange = 0.1f..1.0f
                        )
                    }
                }
            }
        }
    }

    // Pin Active Task Sheet
    if (showTaskSheet) {
        ModalBottomSheet(onDismissRequest = { showTaskSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.focus_pinned_task_label),
                        style = MaterialTheme.typography.headlineSmall
                    )
                    if (timerState.pinnedTaskId != null) {
                        TextButton(onClick = {
                            onPinTask(null)
                            showTaskSheet = false
                        }) {
                            Text("Clear Pin")
                        }
                    }
                }
                if (activeTasks.isEmpty()) {
                    Text(
                        text = "No open study tasks yet. Add one in the Plan tab to pin it here.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    activeTasks.take(8).forEach { task ->
                        val isPinned = task.id == timerState.pinnedTaskId
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (isPinned) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    onPinTask(task)
                                    showTaskSheet = false
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(task.title, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "${task.subject} · ${task.completedBlocks}/${task.estimatedBlocks} blocks",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (isPinned) {
                                    Icon(
                                        Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BreakRecallQuizCard(
    breakQuizState: BreakQuizUiState,
    onInputChange: (String) -> Unit,
    onGenerate: () -> Unit
) {
    val isLoading = breakQuizState.status is BreakQuizStatus.Loading
    val errorMessage = (breakQuizState.status as? BreakQuizStatus.Error)?.message

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f), RoundedCornerShape(22.dp))
            .testTag("break_recall_quiz_card")
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = stringResource(R.string.quiz_card_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                val completedScore = breakQuizState.lastCompletedScore
                if (completedScore != null) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = stringResource(R.string.quiz_last_score_badge, completedScore, 5),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Text(
                text = stringResource(R.string.quiz_card_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedTextField(
                value = breakQuizState.studiedInput,
                onValueChange = onInputChange,
                enabled = !isLoading,
                label = { Text(stringResource(R.string.quiz_input_label)) },
                placeholder = { Text(stringResource(R.string.quiz_input_placeholder)) },
                singleLine = false,
                maxLines = 3,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("break_quiz_topic_input")
            )

            if (errorMessage != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("break_quiz_error_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            if (isLoading) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp)
                        .testTag("break_quiz_loading_row"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.5.dp
                    )
                    Text(
                        text = stringResource(R.string.quiz_loading_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            } else {
                Button(
                    onClick = onGenerate,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("generate_break_quiz_button")
                ) {
                    Icon(
                        imageVector = if (errorMessage != null) Icons.Rounded.Refresh else Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(
                            if (errorMessage != null) R.string.quiz_retry_button else R.string.quiz_generate_button
                        ),
                        style = MaterialTheme.typography.titleSmall
                    )
                }
            }
        }
    }
}

@Composable
private fun SanctuaryTimerDial(
    timerState: TimerUiState,
    strictLockEnabled: Boolean
) {
    val animatedProgress by animateFloatAsState(
        targetValue = timerState.progress,
        animationSpec = spring(stiffness = 220f),
        label = "timer_progress"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "breathing_halo")
    val breathingScale by infiniteTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "halo_scale"
    )

    val primaryColor = MaterialTheme.colorScheme.primary
    val accentColor = MaterialTheme.colorScheme.secondary
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val tickColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
    val surfaceGlow = if (timerState.phase == TimerPhase.STUDY) primaryColor else accentColor
    val isRunning = timerState.status == TimerStatus.RUNNING

    Box(
        modifier = Modifier
            .size(276.dp)
            .testTag("focus_timer_dial"),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeWidth = 14.dp.toPx()
            val radius = (size.minDimension - strokeWidth * 2.4f) / 2f
            val center = Offset(size.width / 2f, size.height / 2f)

            // Soft breathing sanctuary halo when timer is actively running
            if (isRunning) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            surfaceGlow.copy(alpha = 0.14f),
                            surfaceGlow.copy(alpha = 0.0f)
                        ),
                        center = center,
                        radius = radius * 1.24f * breathingScale
                    ),
                    radius = radius * 1.24f * breathingScale,
                    center = center
                )
            }

            // Subtle dial tick marks around inner ring
            val tickCount = 36
            val innerTickR = radius - 16.dp.toPx()
            val outerTickR = radius - 10.dp.toPx()
            for (i in 0 until tickCount) {
                val angleRad = (i * (360.0 / tickCount) - 90.0) * PI / 180.0
                val isMajor = i % 3 == 0
                val startR = if (isMajor) innerTickR - 3.dp.toPx() else innerTickR
                drawLine(
                    color = if (isMajor) tickColor else tickColor.copy(alpha = 0.25f),
                    start = Offset(
                        center.x + (startR * cos(angleRad)).toFloat(),
                        center.y + (startR * sin(angleRad)).toFloat()
                    ),
                    end = Offset(
                        center.x + (outerTickR * cos(angleRad)).toFloat(),
                        center.y + (outerTickR * sin(angleRad)).toFloat()
                    ),
                    strokeWidth = if (isMajor) 2.dp.toPx() else 1.2.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            // Base circular track
            drawCircle(
                color = trackColor,
                radius = radius,
                center = center,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )

            // Active warm arc
            val sweep = 360f * animatedProgress
            if (sweep > 0.5f) {
                drawArc(
                    brush = Brush.sweepGradient(
                        colors = if (timerState.phase == TimerPhase.STUDY) {
                            listOf(primaryColor, accentColor, primaryColor)
                        } else {
                            listOf(accentColor, primaryColor, accentColor)
                        }
                    ),
                    startAngle = -90f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = Offset(center.x - radius, center.y - radius),
                    size = Size(radius * 2f, radius * 2f),
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = if (timerState.phase == TimerPhase.STUDY) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.secondaryContainer
                }
            ) {
                Text(
                    text = if (timerState.phase == TimerPhase.STUDY) {
                        stringResource(R.string.focus_phase_study)
                    } else {
                        stringResource(R.string.focus_phase_break)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (timerState.phase == TimerPhase.STUDY) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }

            Text(
                text = timerState.formattedTime,
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 48.sp,
                letterSpacing = (-1).sp,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.testTag("timer_countdown_text")
            )

            Text(
                text = timerState.selectedSubject,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (timerState.hardLockActive) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.testTag("hard_lock_dial_badge")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = stringResource(R.string.focus_hard_lock_badge),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            } else if (strictLockEnabled && timerState.phase == TimerPhase.STUDY) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = if (timerState.distractionCount == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = if (timerState.distractionCount == 0) {
                            stringResource(R.string.focus_lock_active)
                        } else {
                            "${timerState.distractionCount} slip${if (timerState.distractionCount == 1) "" else "s"}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
