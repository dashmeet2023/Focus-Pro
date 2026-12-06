package com.example.ui.insights

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.QuizResult
import com.example.data.StudySession
import com.example.data.UiState
import com.example.data.UserProfile
import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private data class DayFocusPoint(
    val dayLabel: String,
    val minutes: Int,
    val isToday: Boolean
)

private data class SubjectQuizAverage(
    val subject: String,
    val averageScore: Double,
    val quizCount: Int
)

@Composable
fun InsightsScreen(
    sessionsState: UiState<List<StudySession>>,
    quizResultsState: UiState<List<QuizResult>>,
    profile: UserProfile,
    onDeleteSession: (StudySession) -> Unit
) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        when (sessionsState) {
            UiState.Loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            is UiState.Error -> {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier
                        .padding(20.dp)
                        .fillMaxWidth()
                ) {
                    Text(
                        text = sessionsState.message,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
            is UiState.Success -> {
                val sessions = sessionsState.data
                val quizResults = (quizResultsState as? UiState.Success)?.data.orEmpty()
                val analytics = remember(sessions, profile.dailyGoalMinutes) {
                    computeAnalytics(sessions)
                }
                val quizAverages = remember(quizResults) {
                    computeLast30DayQuizAverages(quizResults)
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 640.dp),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    item {
                        Text(
                            text = stringResource(R.string.insights_title),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }

                    // Today's Daily Goal Hero Card
                    item {
                        val goal = profile.dailyGoalMinutes.toInt().coerceAtLeast(10)
                        val progress = (analytics.todayMinutes.toFloat() / goal.toFloat()).coerceIn(0f, 1f)
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("daily_goal_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = stringResource(R.string.insights_today_progress),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                                    )
                                    Text(
                                        text = "${(progress * 100).toInt()}%",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.secondaryContainer
                                    )
                                }
                                Text(
                                    text = "${analytics.todayMinutes} / $goal min",
                                    style = MaterialTheme.typography.displayMedium,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                LinearProgressIndicator(
                                    progress = { progress },
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    trackColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.22f),
                                    strokeCap = StrokeCap.Round,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(10.dp)
                                        .clip(RoundedCornerShape(50))
                                )
                            }
                        }
                    }

                    // 3 Key Metric Tiles
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            MetricTile(
                                icon = Icons.Rounded.LocalFireDepartment,
                                value = "${analytics.streakDays}d",
                                label = stringResource(R.string.insights_streak_label),
                                modifier = Modifier.weight(1f)
                            )
                            MetricTile(
                                icon = Icons.Rounded.Shield,
                                value = "${analytics.cleanFocusPercent}%",
                                label = stringResource(R.string.insights_shield_score),
                                modifier = Modifier.weight(1f)
                            )
                            MetricTile(
                                icon = Icons.Rounded.Schedule,
                                value = formatMinutesShort(analytics.totalMinutes),
                                label = stringResource(R.string.insights_total_hours),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    if (sessions.isEmpty()) {
                        if (quizAverages.isNotEmpty()) {
                            item {
                                QuizAveragesCard(averages = quizAverages)
                            }
                        }
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.img_focus_zen_1796583617586),
                                    contentDescription = stringResource(R.string.zen_illustration_desc),
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(width = 190.dp, height = 142.dp)
                                        .clip(RoundedCornerShape(22.dp))
                                )
                                Spacer(Modifier.height(14.dp))
                                Text(
                                    text = stringResource(R.string.insights_empty_title),
                                    style = MaterialTheme.typography.headlineSmall
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = stringResource(R.string.insights_empty_subtitle),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        // 7-Day Focus Rhythm Bar Chart
                        item {
                            WeeklyFocusChartCard(points = analytics.last7Days)
                        }

                        // Subject Breakdown
                        if (analytics.bySubject.isNotEmpty()) {
                            item {
                                SubjectBreakdownCard(bySubject = analytics.bySubject)
                            }
                        }

                        // Recall Quiz Averages (Last 30 Days)
                        if (quizAverages.isNotEmpty()) {
                            item {
                                QuizAveragesCard(averages = quizAverages)
                            }
                        }

                        // Recent Sessions History
                        item {
                            Text(
                                text = stringResource(R.string.insights_recent_sessions),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }

                        items(sessions.take(25), key = { it.id }) { session ->
                            SessionHistoryCard(
                                session = session,
                                onDelete = { onDeleteSession(session) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricTile(
    icon: ImageVector,
    value: String,
    label: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun WeeklyFocusChartCard(points: List<DayFocusPoint>) {
    val maxVal = (points.maxOfOrNull { it.minutes } ?: 0).coerceAtLeast(30)
    val primaryColor = MaterialTheme.colorScheme.primary
    val accentColor = MaterialTheme.colorScheme.secondary
    val trackColor = MaterialTheme.colorScheme.surfaceVariant

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.insights_weekly_chart),
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "${points.sumOf { it.minutes }} min total",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(130.dp)
            ) {
                val barCount = points.size.coerceAtLeast(1)
                val slotWidth = size.width / barCount
                val barWidth = (slotWidth * 0.48f).coerceAtMost(28.dp.toPx())
                val corner = CornerRadius(10.dp.toPx(), 10.dp.toPx())

                points.forEachIndexed { index, point ->
                    val left = index * slotWidth + (slotWidth - barWidth) / 2f
                    // Background track bar
                    drawRoundRect(
                        color = trackColor,
                        topLeft = Offset(left, 0f),
                        size = Size(barWidth, size.height),
                        cornerRadius = corner
                    )
                    // Value bar
                    val ratio = (point.minutes.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f)
                    if (ratio > 0f) {
                        val barH = (size.height * ratio).coerceAtLeast(10.dp.toPx())
                        drawRoundRect(
                            color = if (point.isToday) accentColor else primaryColor,
                            topLeft = Offset(left, size.height - barH),
                            size = Size(barWidth, barH),
                            cornerRadius = corner
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceAround
            ) {
                points.forEach { point ->
                    Text(
                        text = point.dayLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (point.isToday) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun SubjectBreakdownCard(bySubject: List<Pair<String, Int>>) {
    val total = bySubject.sumOf { it.second }.coerceAtLeast(1)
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
            Text(
                text = stringResource(R.string.insights_by_subject),
                style = MaterialTheme.typography.titleMedium
            )
            bySubject.take(5).forEach { (subject, minutes) ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(subject, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = formatMinutesShort(minutes),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    LinearProgressIndicator(
                        progress = { (minutes.toFloat() / total.toFloat()).coerceIn(0.04f, 1f) },
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        strokeCap = StrokeCap.Round,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(50))
                    )
                }
            }
        }
    }
}

@Composable
private fun QuizAveragesCard(averages: List<SubjectQuizAverage>) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
            .testTag("insights_quiz_averages_card")
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = stringResource(R.string.insights_quiz_averages_title),
                    style = MaterialTheme.typography.titleMedium
                )
            }
            averages.forEach { item ->
                val quizWord = if (item.quizCount == 1) "quiz" else "quizzes"
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(item.subject, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = stringResource(
                                R.string.insights_quiz_avg_score,
                                item.averageScore,
                                item.quizCount,
                                quizWord
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    LinearProgressIndicator(
                        progress = { (item.averageScore.toFloat() / 5f).coerceIn(0.04f, 1f) },
                        color = MaterialTheme.colorScheme.secondary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        strokeCap = StrokeCap.Round,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(50))
                    )
                }
            }
        }
    }
}

@Composable
private fun SessionHistoryCard(
    session: StudySession,
    onDelete: () -> Unit
) {
    val dateFormatter = remember { SimpleDateFormat("MMM d · h:mm a", Locale.getDefault()) }
    val displayTime = (session.createdAt ?: Timestamp.now()).toDate()
    val cleanSession = session.distractionCount == 0L

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = session.subject,
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = "${session.actualMinutes}m · ${session.modeEnum().label}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (!session.taskTitle.isNullOrBlank()) {
                    Text(
                        text = session.taskTitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = dateFormatter.format(displayTime),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (cleanSession) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.secondaryContainer
                        }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (cleanSession) {
                                Icon(
                                    imageVector = Icons.Rounded.VerifiedUser,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                            Text(
                                text = if (cleanSession) {
                                    stringResource(R.string.insights_zero_distractions)
                                } else {
                                    "${session.distractionCount} slip${if (session.distractionCount == 1L) "" else "s"}"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (cleanSession) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                }
                            )
                        }
                    }
                }
            }

            IconButton(
                onClick = onDelete,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(
                    imageVector = Icons.Outlined.Delete,
                    contentDescription = "Delete session log",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

private data class StudyAnalytics(
    val todayMinutes: Int,
    val totalMinutes: Int,
    val streakDays: Int,
    val cleanFocusPercent: Int,
    val last7Days: List<DayFocusPoint>,
    val bySubject: List<Pair<String, Int>>
)

private fun computeAnalytics(sessions: List<StudySession>): StudyAnalytics {
    val dayKeyFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val dayLabelFmt = SimpleDateFormat("EEE", Locale.getDefault())
    val todayCal = Calendar.getInstance()
    val todayKey = dayKeyFmt.format(todayCal.time)

    val minutesByDay = mutableMapOf<String, Int>()
    val minutesBySubject = mutableMapOf<String, Int>()
    var totalMinutes = 0
    var cleanCount = 0

    sessions.forEach { session ->
        val mins = session.actualMinutes.toInt().coerceAtLeast(0)
        totalMinutes += mins
        if (session.distractionCount == 0L) cleanCount++
        val date = (session.createdAt ?: Timestamp.now()).toDate()
        val key = dayKeyFmt.format(date)
        minutesByDay[key] = (minutesByDay[key] ?: 0) + mins
        minutesBySubject[session.subject] = (minutesBySubject[session.subject] ?: 0) + mins
    }

    val last7 = (6 downTo 0).map { daysAgo ->
        val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -daysAgo) }
        val key = dayKeyFmt.format(cal.time)
        DayFocusPoint(
            dayLabel = dayLabelFmt.format(cal.time).take(3),
            minutes = minutesByDay[key] ?: 0,
            isToday = daysAgo == 0
        )
    }

    // Calculate consecutive study day streak ending today or yesterday
    var streak = 0
    val cursor = Calendar.getInstance()
    if ((minutesByDay[dayKeyFmt.format(cursor.time)] ?: 0) == 0) {
        cursor.add(Calendar.DAY_OF_YEAR, -1)
    }
    while ((minutesByDay[dayKeyFmt.format(cursor.time)] ?: 0) > 0) {
        streak++
        cursor.add(Calendar.DAY_OF_YEAR, -1)
    }

    val cleanPercent = if (sessions.isEmpty()) 100 else (cleanCount * 100) / sessions.size
    val sortedSubjects = minutesBySubject.entries
        .sortedByDescending { it.value }
        .map { it.key to it.value }

    return StudyAnalytics(
        todayMinutes = minutesByDay[todayKey] ?: 0,
        totalMinutes = totalMinutes,
        streakDays = streak,
        cleanFocusPercent = cleanPercent,
        last7Days = last7,
        bySubject = sortedSubjects
    )
}

private fun computeLast30DayQuizAverages(results: List<QuizResult>): List<SubjectQuizAverage> {
    val cutoffMs = System.currentTimeMillis() - (30L * 24L * 60L * 60L * 1000L)
    val recent = results.filter { result ->
        val tsMs = (result.createdAt ?: Timestamp.now()).toDate().time
        tsMs >= cutoffMs
    }
    if (recent.isEmpty()) return emptyList()

    return recent
        .groupBy { it.subject.trim().ifEmpty { "General Study" } }
        .map { (subject, list) ->
            val avg = list.map { it.score.coerceIn(0L, 5L).toDouble() }.average()
            SubjectQuizAverage(
                subject = subject,
                averageScore = avg,
                quizCount = list.size
            )
        }
        .sortedWith(
            compareByDescending<SubjectQuizAverage> { it.averageScore }
                .thenByDescending { it.quizCount }
        )
}

private fun formatMinutesShort(minutes: Int): String {
    return if (minutes < 60) {
        "${minutes}m"
    } else {
        val h = minutes / 60
        val m = minutes % 60
        if (m == 0) "${h}h" else "${h}h ${m}m"
    }
}
