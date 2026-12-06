package com.example.ui.rooms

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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.RoomCodeGenerator
import com.example.data.RoomMember
import com.example.data.RoomMemberState
import com.example.data.RoomStatus
import com.example.data.StudyRoom
import com.example.data.StudyRoomErrorCode
import com.example.ui.StudyRoomUiState
import com.example.ui.theme.JetBrainsMonoFontFamily

private val RoomDurationPresets = listOf(15, 25, 45, 60, 90, 120)

@Composable
fun roomErrorMessage(code: StudyRoomErrorCode): String = when (code) {
    StudyRoomErrorCode.INVALID_CODE -> stringResource(R.string.rooms_error_invalid_code)
    StudyRoomErrorCode.NOT_FOUND -> stringResource(R.string.rooms_error_not_found)
    StudyRoomErrorCode.ROOM_ENDED -> stringResource(R.string.rooms_error_ended)
    StudyRoomErrorCode.ROOM_FULL -> stringResource(R.string.rooms_error_full)
    StudyRoomErrorCode.SESSION_EXPIRED -> stringResource(R.string.rooms_error_expired)
    StudyRoomErrorCode.OFFLINE -> stringResource(R.string.rooms_error_offline)
    StudyRoomErrorCode.AUTH_REQUIRED -> stringResource(R.string.rooms_error_auth)
    StudyRoomErrorCode.NOT_HOST -> stringResource(R.string.rooms_error_not_host)
    StudyRoomErrorCode.UNKNOWN -> stringResource(R.string.rooms_error_unknown)
}

/**
 * Entry point shown on FocusScreen when idle: either invites user to "Study with friends"
 * or displays a live Lobby banner if currently waiting in a room.
 */
@Composable
fun StudyWithFriendsEntryCard(
    roomState: StudyRoomUiState,
    onOpenRooms: () -> Unit,
    modifier: Modifier = Modifier
) {
    val waitingRoom = roomState.activeRoom?.takeIf { it.statusEnum() == RoomStatus.WAITING }
    val memberCount = roomState.members.size.coerceAtLeast(waitingRoom?.memberUids?.size ?: 0)

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (waitingRoom != null) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.8f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLowest
        },
        tonalElevation = if (waitingRoom != null) 2.dp else 1.dp,
        modifier = modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = if (waitingRoom != null) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                } else {
                    MaterialTheme.colorScheme.outlineVariant
                },
                shape = RoundedCornerShape(20.dp)
            )
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onOpenRooms)
            .testTag("study_with_friends_button")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(
                        if (waitingRoom != null) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.primaryContainer
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Groups,
                    contentDescription = null,
                    tint = if (waitingRoom != null) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (waitingRoom != null) {
                        stringResource(R.string.rooms_lobby_banner_title, waitingRoom.code)
                    } else {
                        stringResource(R.string.rooms_entry_button)
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = if (waitingRoom != null) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                )
                Text(
                    text = if (waitingRoom != null) {
                        stringResource(
                            R.string.rooms_lobby_banner_subtitle,
                            memberCount,
                            RoomCodeGenerator.MAX_MEMBERS,
                            waitingRoom.focusMinutes.toInt()
                        )
                    } else {
                        stringResource(R.string.rooms_entry_subtitle)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (waitingRoom != null) {
                        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.primary
            ) {
                Text(
                    text = if (waitingRoom != null) "Lobby" else "Rooms",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
    }
}

/**
 * Live member status panel displayed directly on FocusScreen during an active group study session.
 * Remains visible even when Hard Focus Lock is engaged so everyone sees live progress.
 */
@Composable
fun LiveRoomSessionPanel(
    room: StudyRoom,
    members: List<RoomMember>,
    currentUserId: String,
    clockNowMillis: Long,
    connectionWarning: Boolean,
    canLeavePanel: Boolean,
    showShareButton: Boolean,
    onShareCode: (code: String, focusMinutes: Int) -> Unit,
    onLeaveRoom: () -> Unit,
    modifier: Modifier = Modifier
) {
    val focusingCount = members.count { it.stateEnum() == RoomMemberState.FOCUSING }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        tonalElevation = 1.dp,
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
            .testTag("live_room_session_panel")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Groups,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Column {
                        Text(
                            text = stringResource(R.string.rooms_live_panel_title, room.code),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(
                                R.string.rooms_live_panel_count,
                                focusingCount,
                                members.size.coerceAtLeast(1)
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (canLeavePanel) {
                        TextButton(
                            onClick = onLeaveRoom,
                            modifier = Modifier.testTag("live_room_leave_button")
                        ) {
                            Text(stringResource(R.string.rooms_leave_room))
                        }
                    } else if (showShareButton) {
                        IconButton(
                            onClick = { onShareCode(room.code, room.focusMinutes.toInt()) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("live_room_share_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = stringResource(R.string.rooms_share_button),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            if (connectionWarning) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CloudOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(R.string.rooms_live_offline_warning),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                members.forEach { member ->
                    RoomMemberRow(
                        member = member,
                        isHost = member.userId == room.hostId,
                        isCurrentUser = member.userId == currentUserId,
                        clockNowMillis = clockNowMillis,
                        showOfflineCheck = true
                    )
                }
            }
        }
    }
}

/**
 * Full-screen Material 3 modal handling Create Room, Join Room, Guest Sign-In prompt,
 * and the live Room Lobby (with Share sheet and Host "Start for everyone").
 */
@Composable
fun StudyRoomModalDialog(
    roomState: StudyRoomUiState,
    isSignedIn: Boolean,
    isSigningIn: Boolean,
    currentUserId: String,
    onDismiss: () -> Unit,
    onSignInWithGoogle: () -> Unit,
    onCreateRoom: (focusMinutes: Int) -> Unit,
    onJoinRoom: (code: String) -> Unit,
    onStartRoom: () -> Unit,
    onLeaveRoom: () -> Unit,
    onEndRoom: () -> Unit,
    onShareCode: (code: String, focusMinutes: Int) -> Unit,
    onCopyCode: (code: String) -> Unit,
    onClearError: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 600.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    // Header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (roomState.activeRoom != null) {
                                stringResource(R.string.rooms_lobby_title)
                            } else {
                                stringResource(R.string.rooms_modal_title)
                            },
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("close_rooms_modal_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.rooms_close_desc)
                            )
                        }
                    }

                    if (!isSignedIn) {
                        GuestSignInPrompt(
                            isSigningIn = isSigningIn,
                            onSignInWithGoogle = onSignInWithGoogle
                        )
                    } else if (roomState.activeRoom != null) {
                        RoomLobbyContent(
                            room = roomState.activeRoom,
                            members = roomState.members,
                            currentUserId = currentUserId,
                            clockNowMillis = roomState.clockNowMillis,
                            isLoading = roomState.isLoading,
                            errorCode = roomState.errorCode,
                            connectionWarning = roomState.connectionWarning,
                            onShareCode = onShareCode,
                            onCopyCode = onCopyCode,
                            onStartRoom = onStartRoom,
                            onLeaveRoom = onLeaveRoom,
                            onEndRoom = onEndRoom
                        )
                    } else {
                        CreateOrJoinRoomContent(
                            isLoading = roomState.isLoading,
                            errorCode = roomState.errorCode,
                            onCreateRoom = onCreateRoom,
                            onJoinRoom = onJoinRoom,
                            onClearError = onClearError
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GuestSignInPrompt(
    isSigningIn: Boolean,
    onSignInWithGoogle: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(24.dp))
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Groups,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(30.dp)
                )
            }
            Text(
                text = stringResource(R.string.rooms_guest_title),
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center
            )
            Text(
                text = stringResource(R.string.rooms_guest_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Button(
                onClick = onSignInWithGoogle,
                enabled = !isSigningIn,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("rooms_google_signin_button")
            ) {
                if (isSigningIn) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Text(stringResource(R.string.auth_sign_in_google))
                }
            }
        }
    }
}

@Composable
private fun CreateOrJoinRoomContent(
    isLoading: Boolean,
    errorCode: StudyRoomErrorCode?,
    onCreateRoom: (Int) -> Unit,
    onJoinRoom: (String) -> Unit,
    onClearError: () -> Unit
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Create, 1 = Join
    var selectedMinutes by rememberSaveable { mutableIntStateOf(25) }
    var joinCode by rememberSaveable { mutableStateOf("") }

    // Segmented Mode Switcher
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        FilterChip(
            selected = selectedTab == 0,
            onClick = {
                selectedTab = 0
                onClearError()
            },
            label = {
                Text(
                    text = stringResource(R.string.rooms_tab_create),
                    modifier = Modifier.padding(vertical = 4.dp)
                )
            },
            colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
            ),
            modifier = Modifier
                .weight(1f)
                .testTag("rooms_tab_create")
        )
        FilterChip(
            selected = selectedTab == 1,
            onClick = {
                selectedTab = 1
                onClearError()
            },
            label = {
                Text(
                    text = stringResource(R.string.rooms_tab_join),
                    modifier = Modifier.padding(vertical = 4.dp)
                )
            },
            colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
            ),
            modifier = Modifier
                .weight(1f)
                .testTag("rooms_tab_join")
        )
    }

    if (errorCode != null) {
        RoomErrorBanner(message = roomErrorMessage(errorCode))
    }

    if (selectedTab == 0) {
        // CREATE ROOM
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(24.dp))
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.rooms_duration_label),
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = stringResource(R.string.rooms_duration_minutes, selectedMinutes),
                        style = MaterialTheme.typography.titleLarge.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    RoomDurationPresets.forEach { preset ->
                        FilterChip(
                            selected = selectedMinutes == preset,
                            onClick = { selectedMinutes = preset },
                            label = { Text("${preset}m") },
                            modifier = Modifier.testTag("room_preset_$preset")
                        )
                    }
                }

                Slider(
                    value = selectedMinutes.toFloat(),
                    onValueChange = { raw ->
                        val snapped = ((raw / 5f).toInt() * 5).coerceIn(
                            RoomCodeGenerator.MIN_FOCUS_MINUTES,
                            RoomCodeGenerator.MAX_FOCUS_MINUTES
                        )
                        selectedMinutes = snapped
                    },
                    valueRange = RoomCodeGenerator.MIN_FOCUS_MINUTES.toFloat()..RoomCodeGenerator.MAX_FOCUS_MINUTES.toFloat(),
                    steps = 34,
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary
                    )
                )

                Button(
                    onClick = { onCreateRoom(selectedMinutes) },
                    enabled = !isLoading,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("create_room_submit_button")
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(R.string.rooms_creating))
                    } else {
                        Icon(Icons.Rounded.Groups, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.rooms_create_cta),
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                }
            }
        }
    } else {
        // JOIN ROOM
        val normalized = RoomCodeGenerator.normalizeCode(joinCode)
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(24.dp))
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                OutlinedTextField(
                    value = joinCode,
                    onValueChange = { input ->
                        val cleaned = input.uppercase().filter { it.isLetterOrDigit() }.take(RoomCodeGenerator.CODE_LENGTH)
                        joinCode = cleaned
                        if (errorCode != null) onClearError()
                    },
                    label = { Text(stringResource(R.string.rooms_join_code_label)) },
                    placeholder = { Text(stringResource(R.string.rooms_join_code_placeholder)) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.headlineSmall.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        letterSpacing = 4.sp
                    ),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (normalized.length == RoomCodeGenerator.CODE_LENGTH && !isLoading) {
                                onJoinRoom(normalized)
                            }
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("join_room_code_input")
                )

                Button(
                    onClick = { onJoinRoom(normalized) },
                    enabled = !isLoading && normalized.isNotEmpty(),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("join_room_submit_button")
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(R.string.rooms_joining))
                    } else {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.rooms_join_cta),
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RoomLobbyContent(
    room: StudyRoom,
    members: List<RoomMember>,
    currentUserId: String,
    clockNowMillis: Long,
    isLoading: Boolean,
    errorCode: StudyRoomErrorCode?,
    connectionWarning: Boolean,
    onShareCode: (code: String, focusMinutes: Int) -> Unit,
    onCopyCode: (code: String) -> Unit,
    onStartRoom: () -> Unit,
    onLeaveRoom: () -> Unit,
    onEndRoom: () -> Unit
) {
    val isHost = room.hostId == currentUserId

    if (errorCode != null) {
        RoomErrorBanner(message = roomErrorMessage(errorCode))
    }

    if (connectionWarning) {
        RoomErrorBanner(message = stringResource(R.string.rooms_live_offline_warning))
    }

    // Room Code Showcase Card
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.rooms_code_label),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
            )
            Text(
                text = room.code.chunked(3).joinToString(" "),
                style = MaterialTheme.typography.displaySmall.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 6.sp
                ),
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.testTag("room_lobby_code_text")
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Timer,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = stringResource(R.string.rooms_duration_minutes, room.focusMinutes.toInt()),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { onShareCode(room.code, room.focusMinutes.toInt()) },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("room_share_button")
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.rooms_share_button))
                }
                OutlinedButton(
                    onClick = { onCopyCode(room.code) },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("room_copy_button")
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.rooms_copy_button))
                }
            }
        }
    }

    // Live Member List Card
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(
                    R.string.rooms_members_heading,
                    members.size.coerceAtLeast(room.memberUids.size),
                    RoomCodeGenerator.MAX_MEMBERS
                ),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            members.forEach { member ->
                RoomMemberRow(
                    member = member,
                    isHost = member.userId == room.hostId,
                    isCurrentUser = member.userId == currentUserId,
                    clockNowMillis = clockNowMillis,
                    showOfflineCheck = true
                )
            }
        }
    }

    // Host Start Button OR Waiting Notice
    if (isHost) {
        Button(
            onClick = onStartRoom,
            enabled = !isLoading,
            shape = RoundedCornerShape(20.dp),
            contentPadding = PaddingValues(vertical = 16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .testTag("room_start_for_everyone_button")
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary
                )
            } else {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.rooms_start_for_everyone),
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }
    } else {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.HourglassTop,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer
                )
                Text(
                    text = stringResource(R.string.rooms_waiting_for_host, room.hostName),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
        }
    }

    // Leave / End Actions
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OutlinedButton(
            onClick = onLeaveRoom,
            enabled = !isLoading,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("room_leave_button")
        ) {
            Text(stringResource(R.string.rooms_leave_room))
        }
        if (isHost) {
            FilledTonalButton(
                onClick = onEndRoom,
                enabled = !isLoading,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("room_end_button")
            ) {
                Text(stringResource(R.string.rooms_end_room))
            }
        }
    }
}

/**
 * Results screen displayed automatically when every member in the group study room
 * reaches DONE or QUIT.
 */
@Composable
fun RoomResultsDialog(
    room: StudyRoom,
    members: List<RoomMember>,
    currentUserId: String,
    onDone: () -> Unit
) {
    val finishedMembers = remember(members) {
        members.filter { it.stateEnum() == RoomMemberState.DONE }
    }
    val quitMembers = remember(members) {
        members.filter { it.stateEnum() == RoomMemberState.QUIT }
    }

    Dialog(
        onDismissRequest = onDone,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 600.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp, vertical = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Groups,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(34.dp)
                        )
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.rooms_results_title),
                            style = MaterialTheme.typography.headlineMedium,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = stringResource(
                                R.string.rooms_results_subtitle,
                                room.code,
                                room.focusMinutes.toInt()
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = stringResource(
                                R.string.rooms_results_summary,
                                finishedMembers.size,
                                quitMembers.size
                            ),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    // Finished Group
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = stringResource(R.string.rooms_results_finished_header, finishedMembers.size),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            if (finishedMembers.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.rooms_results_none_finished),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                finishedMembers.forEach { member ->
                                    RoomMemberRow(
                                        member = member,
                                        isHost = member.userId == room.hostId,
                                        isCurrentUser = member.userId == currentUserId,
                                        clockNowMillis = System.currentTimeMillis(),
                                        showOfflineCheck = false
                                    )
                                }
                            }
                        }
                    }

                    // Quit Early Group
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Flag,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = stringResource(R.string.rooms_results_quit_header, quitMembers.size),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            if (quitMembers.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.rooms_results_none_quit),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            } else {
                                quitMembers.forEach { member ->
                                    RoomMemberRow(
                                        member = member,
                                        isHost = member.userId == room.hostId,
                                        isCurrentUser = member.userId == currentUserId,
                                        clockNowMillis = System.currentTimeMillis(),
                                        showOfflineCheck = false
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Button(
                        onClick = onDone,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("room_results_done_button")
                    ) {
                        Text(
                            text = stringResource(R.string.rooms_results_done_cta),
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RoomMemberRow(
    member: RoomMember,
    isHost: Boolean,
    isCurrentUser: Boolean,
    clockNowMillis: Long,
    showOfflineCheck: Boolean
) {
    val state = member.stateEnum()
    val isOffline = showOfflineCheck &&
        (state == RoomMemberState.FOCUSING || state == RoomMemberState.WAITING) &&
        RoomCodeGenerator.isMemberOffline(member.lastSeen?.toDate()?.time, clockNowMillis)

    val stateLabel = when (state) {
        RoomMemberState.WAITING -> stringResource(R.string.rooms_state_waiting)
        RoomMemberState.FOCUSING -> stringResource(R.string.rooms_state_focusing)
        RoomMemberState.QUIT -> stringResource(R.string.rooms_state_quit)
        RoomMemberState.DONE -> stringResource(R.string.rooms_state_done)
    }

    val badgeContainer = when (state) {
        RoomMemberState.FOCUSING -> MaterialTheme.colorScheme.primaryContainer
        RoomMemberState.DONE -> MaterialTheme.colorScheme.secondaryContainer
        RoomMemberState.QUIT -> MaterialTheme.colorScheme.errorContainer
        RoomMemberState.WAITING -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val badgeContent = when (state) {
        RoomMemberState.FOCUSING -> MaterialTheme.colorScheme.onPrimaryContainer
        RoomMemberState.DONE -> MaterialTheme.colorScheme.onSecondaryContainer
        RoomMemberState.QUIT -> MaterialTheme.colorScheme.onErrorContainer
        RoomMemberState.WAITING -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    val initial = member.displayName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(badgeContainer),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = initial,
                style = MaterialTheme.typography.labelLarge,
                color = badgeContent,
                fontWeight = FontWeight.Bold
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = member.displayName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (isCurrentUser) {
                    Text(
                        text = "(${stringResource(R.string.rooms_badge_you)})",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (isHost) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.tertiaryContainer
                    ) {
                        Text(
                            text = stringResource(R.string.rooms_badge_host),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (isOffline) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CloudOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = stringResource(R.string.rooms_state_offline),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            Surface(
                shape = RoundedCornerShape(50),
                color = badgeContainer
            ) {
                Text(
                    text = stateLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = badgeContent,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun RoomErrorBanner(message: String) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("room_error_banner")
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
        }
    }
}
