package com.example.ui.shield

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.SoundscapeType
import com.example.data.UserProfile
import com.example.lock.AllowedAppsProvider

@Composable
fun ShieldProfileScreen(
    isSignedIn: Boolean,
    isSigningIn: Boolean,
    isHardLocked: Boolean,
    userDisplayName: String,
    userEmail: String?,
    profile: UserProfile,
    hasDndPermission: Boolean,
    allowedApps: Set<String>,
    onOpenDndSettings: () -> Unit,
    onUpdateAutoDnd: (Boolean) -> Unit,
    onUpdateStrictLock: (Boolean) -> Unit,
    onUpdateAllowedApps: (Set<String>) -> Unit,
    onUpdateKeepScreenOn: (Boolean) -> Unit,
    onUpdateDailyGoal: (Int) -> Unit,
    onUpdateDefaultSoundscape: (SoundscapeType) -> Unit,
    onSignInWithGoogle: () -> Unit,
    onSignOut: () -> Unit
) {
    var goalSliderValue by remember(profile.dailyGoalMinutes) {
        mutableFloatStateOf(profile.dailyGoalMinutes.toFloat().coerceIn(30f, 360f))
    }
    var showAllowedAppsPicker by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = stringResource(R.string.shield_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )

            // Account Header Card
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
            ) {
                if (isSignedIn) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        val initials = userDisplayName.trim()
                            .split(" ")
                            .take(2)
                            .mapNotNull { it.firstOrNull()?.uppercaseChar() }
                            .joinToString("")
                            .ifEmpty { "Q" }

                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = initials,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = userDisplayName.ifBlank { "Scholar" },
                                style = MaterialTheme.typography.titleMedium
                            )
                            if (!userEmail.isNullOrBlank()) {
                                Text(
                                    text = userEmail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = onSignOut,
                            enabled = !isHardLocked,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.testTag("sign_out_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Logout,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.shield_sign_out))
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.shield_guest_title),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = stringResource(R.string.shield_guest_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = onSignInWithGoogle,
                            enabled = !isSigningIn && !isHardLocked,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("shield_google_sign_in_button")
                        ) {
                            if (isSigningIn) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Login,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.auth_sign_in_google))
                            }
                        }
                    }
                }
            }

            // Real Android Do Not Disturb Access Card
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = if (hasDndPermission) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                } else {
                    MaterialTheme.colorScheme.secondaryContainer
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = if (hasDndPermission) Icons.Rounded.CheckCircle else Icons.Rounded.DoNotDisturbOn,
                            contentDescription = null,
                            tint = if (hasDndPermission) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
                        )
                        Text(
                            text = stringResource(R.string.shield_dnd_card_title),
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    Text(
                        text = if (hasDndPermission) {
                            stringResource(R.string.shield_dnd_granted)
                        } else {
                            stringResource(R.string.shield_dnd_missing)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!hasDndPermission) {
                        Button(
                            onClick = onOpenDndSettings,
                            enabled = !isHardLocked,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.testTag("open_dnd_settings_button")
                        ) {
                            Text(stringResource(R.string.shield_dnd_grant_btn))
                        }
                    }
                }
            }

            // Distraction Shield Toggles
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    ShieldToggleRow(
                        icon = Icons.Rounded.DoNotDisturbOn,
                        title = stringResource(R.string.shield_auto_dnd_title),
                        description = stringResource(R.string.shield_auto_dnd_desc),
                        checked = profile.autoDndEnabled,
                        onCheckedChange = onUpdateAutoDnd,
                        tag = "toggle_auto_dnd"
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 12.dp),
                        color = MaterialTheme.colorScheme.outlineVariant
                    )
                    ShieldToggleRow(
                        icon = Icons.Rounded.Shield,
                        title = stringResource(R.string.shield_strict_lock_title),
                        description = if (isHardLocked) {
                            "${stringResource(R.string.shield_strict_lock_desc)} (${stringResource(R.string.shield_strict_lock_frozen)})"
                        } else {
                            stringResource(R.string.shield_strict_lock_desc)
                        },
                        checked = profile.strictFocusEnabled,
                        enabled = !isHardLocked,
                        onCheckedChange = onUpdateStrictLock,
                        tag = "toggle_strict_lock"
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 12.dp),
                        color = MaterialTheme.colorScheme.outlineVariant
                    )
                    val allowedAppsSummary = if (allowedApps.isEmpty()) {
                        stringResource(R.string.shield_allowed_apps_none, AllowedAppsProvider.MAX_ALLOWED_APPS)
                    } else {
                        stringResource(
                            R.string.shield_allowed_apps_count,
                            allowedApps.size,
                            AllowedAppsProvider.MAX_ALLOWED_APPS
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .alpha(if (isHardLocked) 0.5f else 1f)
                            .clickable(enabled = !isHardLocked) { showAllowedAppsPicker = true }
                            .padding(vertical = 4.dp)
                            .testTag("allowed_apps_settings_row"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Apps,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.shield_allowed_apps_title),
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = if (isHardLocked) {
                                    "$allowedAppsSummary (${stringResource(R.string.shield_strict_lock_frozen)})"
                                } else {
                                    allowedAppsSummary
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 12.dp),
                        color = MaterialTheme.colorScheme.outlineVariant
                    )
                    ShieldToggleRow(
                        icon = Icons.Rounded.PhoneAndroid,
                        title = stringResource(R.string.shield_keep_awake_title),
                        description = stringResource(R.string.shield_keep_awake_desc),
                        checked = profile.keepScreenOn,
                        onCheckedChange = onUpdateKeepScreenOn,
                        tag = "toggle_keep_awake"
                    )
                }
            }

            // Daily Goal & Default Soundscape
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.shield_daily_goal_title),
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "${goalSliderValue.toInt()} min / day",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = goalSliderValue,
                        onValueChange = { goalSliderValue = ((it / 15f).toInt() * 15).toFloat().coerceIn(30f, 360f) },
                        onValueChangeFinished = { onUpdateDailyGoal(goalSliderValue.toInt()) },
                        valueRange = 30f..360f,
                        steps = 21
                    )

                    Text(
                        text = stringResource(R.string.shield_default_sound_title),
                        style = MaterialTheme.typography.titleSmall
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SoundscapeType.entries.forEach { sound ->
                            FilterChip(
                                selected = profile.soundscapeEnum() == sound,
                                onClick = { onUpdateDefaultSoundscape(sound) },
                                label = { Text(sound.label) }
                            )
                        }
                    }
                }
            }

            // Study Hygiene Rituals
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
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
                            imageVector = Icons.Rounded.Lightbulb,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = stringResource(R.string.shield_tips_title),
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                    Text("• ${stringResource(R.string.shield_tip_1)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("• ${stringResource(R.string.shield_tip_2)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("• ${stringResource(R.string.shield_tip_3)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }

    if (showAllowedAppsPicker && !isHardLocked) {
        AllowedAppsPickerSheet(
            selectedPackages = allowedApps,
            onSelectionChanged = onUpdateAllowedApps,
            onDismiss = { showAllowedAppsPicker = false }
        )
    }
}

@Composable
private fun ShieldToggleRow(
    icon: ImageVector,
    title: String,
    description: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
    tag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag)
        )
    }
}
