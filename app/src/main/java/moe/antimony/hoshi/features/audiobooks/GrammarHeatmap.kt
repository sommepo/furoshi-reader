package moe.antimony.hoshi.features.audiobooks

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import moe.antimony.hoshi.R

enum class GrammarDayListeningStatus {
    NotStudied,
    ToListen,
    Partial,
    AllListened,
}

data class GrammarDaySummary(
    val date: LocalDate,
    val record: StudyDayRecord,
    val chapters: StudyListChapters,
    val listenedCount: Int,
    val status: GrammarDayListeningStatus,
) {
    val totalChapters: Int get() = chapters.chapters.size
    val unlistenedChapters: List<AudiobookSearchResult>
        get() = chapters.chapters
}

internal fun grammarDayListeningStatus(
    chapters: StudyListChapters,
    listenedKeys: Set<String>,
): GrammarDayListeningStatus {
    val list = chapters.chapters
    if (list.isEmpty()) return GrammarDayListeningStatus.NotStudied
    val listened = list.count { audiobookChapterListenKey(it) in listenedKeys }
    return when {
        listened == 0 -> GrammarDayListeningStatus.ToListen
        listened >= list.size -> GrammarDayListeningStatus.AllListened
        else -> GrammarDayListeningStatus.Partial
    }
}

internal fun grammarHeatmapWeeks(
    today: LocalDate,
    weekCount: Int = 16,
): List<List<LocalDate?>> {
    val endOfWeekOffset = (DayOfWeek.SATURDAY.value - (today.dayOfWeek.value % 7) + 7) % 7
    val endSaturday = today.plusDays(endOfWeekOffset.toLong())
    val startSunday = endSaturday.minusDays((weekCount * 7L) - 1L)
    return (0 until weekCount).map { weekIndex ->
        val weekStart = startSunday.plusDays(weekIndex * 7L)
        (0 until 7).map { dayOffset ->
            val date = weekStart.plusDays(dayOffset.toLong())
            date.takeIf { !it.isAfter(today) }
        }
    }
}

private val SelectedDayFormatter = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault())

@Composable
internal fun GrammarHeatmapCard(
    today: LocalDate,
    daysByDate: Map<LocalDate, GrammarDaySummary>,
    listenedKeys: Set<String>,
    selectedDate: LocalDate,
    totalToListen: Int,
    onSelectDate: (LocalDate) -> Unit,
    onPlayUnlistenedQueue: () -> Unit,
    onPlayDayUnlistened: (LocalDate) -> Unit,
    onOpenChapter: (AudiobookSearchResult) -> Unit,
    onToggleListened: (AudiobookSearchResult) -> Unit,
    modifier: Modifier = Modifier,
) {
    val weeks = grammarHeatmapWeeks(today = today, weekCount = 16)
    val scrollState = rememberScrollState()
    LaunchedEffect(weeks.size) {
        scrollState.scrollTo(scrollState.maxValue)
    }
    val ink = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val outline = MaterialTheme.colorScheme.outlineVariant

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, outline),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.grammar_heatmap_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = if (totalToListen > 0) {
                            stringResource(R.string.grammar_heatmap_to_listen_count, totalToListen)
                        } else {
                            stringResource(R.string.grammar_heatmap_all_caught_up)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = muted,
                    )
                }
                if (totalToListen > 0) {
                    FilledTonalButton(onClick = onPlayUnlistenedQueue) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.grammar_heatmap_play_queue))
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(scrollState),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                var lastMonth = -1
                weeks.forEach { week ->
                    val firstDay = week.firstNotNullOfOrNull { it }
                    val monthLabel = if (firstDay != null && firstDay.monthValue != lastMonth) {
                        lastMonth = firstDay.monthValue
                        firstDay.month.getDisplayName(TextStyle.SHORT, Locale.getDefault())
                    } else {
                        ""
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(
                            text = monthLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = muted,
                            maxLines = 1,
                            modifier = Modifier.height(16.dp),
                        )
                        week.forEach { date ->
                            if (date == null) {
                                Spacer(Modifier.size(16.dp))
                            } else {
                                val summary = daysByDate[date]
                                val status = summary?.status ?: GrammarDayListeningStatus.NotStudied
                                val isSelected = date == selectedDate
                                val isToday = date == today
                                Box(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clickable { onSelectDate(date) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Canvas(modifier = Modifier.size(16.dp)) {
                                        val radius = size.minDimension / 2f
                                        val center = Offset(size.width / 2f, size.height / 2f)
                                        when (status) {
                                            GrammarDayListeningStatus.NotStudied -> {
                                                drawCircle(
                                                    color = outline.copy(alpha = 0.65f),
                                                    radius = radius * 0.72f,
                                                    center = center,
                                                    style = Stroke(width = 1.2.dp.toPx()),
                                                )
                                            }
                                            GrammarDayListeningStatus.ToListen -> {
                                                // Hollow bold circle + center dot = To Listen (E-ink crisp!)
                                                drawCircle(
                                                    color = ink,
                                                    radius = radius * 0.76f,
                                                    center = center,
                                                    style = Stroke(width = 2.dp.toPx()),
                                                )
                                                drawCircle(
                                                    color = ink,
                                                    radius = radius * 0.28f,
                                                    center = center,
                                                )
                                            }
                                            GrammarDayListeningStatus.Partial -> {
                                                drawCircle(
                                                    color = ink,
                                                    radius = radius * 0.76f,
                                                    center = center,
                                                    style = Stroke(width = 1.6.dp.toPx()),
                                                )
                                                drawArc(
                                                    color = ink,
                                                    startAngle = -90f,
                                                    sweepAngle = 180f,
                                                    useCenter = true,
                                                    topLeft = Offset(center.x - radius * 0.72f, center.y - radius * 0.72f),
                                                    size = Size(radius * 1.44f, radius * 1.44f),
                                                )
                                            }
                                            GrammarDayListeningStatus.AllListened -> {
                                                drawCircle(
                                                    color = ink,
                                                    radius = radius * 0.78f,
                                                    center = center,
                                                )
                                            }
                                        }
                                        if (isSelected || isToday) {
                                            drawCircle(
                                                color = ink,
                                                radius = radius,
                                                center = center,
                                                style = Stroke(width = if (isSelected) 1.8.dp.toPx() else 1.dp.toPx()),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Legend
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.grammar_heatmap_legend),
                    style = MaterialTheme.typography.labelSmall,
                    color = muted,
                )
            }

            // Selected Day Details
            val selectedSummary = daysByDate[selectedDate]
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, outline),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val dayUnlistened = selectedSummary?.chapters?.chapters?.count {
                        audiobookChapterListenKey(it) !in listenedKeys
                    } ?: 0
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = selectedDate.format(SelectedDayFormatter),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = if (selectedSummary == null || selectedSummary.totalChapters == 0) {
                                    stringResource(R.string.grammar_heatmap_day_empty)
                                } else {
                                    stringResource(
                                        R.string.grammar_heatmap_day_summary,
                                        selectedSummary.listenedCount,
                                        selectedSummary.totalChapters,
                                    )
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = muted,
                            )
                        }
                        if (dayUnlistened > 0) {
                            FilledTonalButton(onClick = { onPlayDayUnlistened(selectedDate) }) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.grammar_heatmap_play_day, dayUnlistened))
                            }
                        }
                    }
                    selectedSummary?.chapters?.chapters?.forEach { result ->
                        val isListened = audiobookChapterListenKey(result) in listenedKeys
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenChapter(result) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            IconButton(
                                onClick = { onToggleListened(result) },
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(
                                    imageVector = if (isListened) {
                                        Icons.Rounded.CheckCircle
                                    } else {
                                        Icons.Rounded.RadioButtonUnchecked
                                    },
                                    contentDescription = stringResource(
                                        if (isListened) {
                                            R.string.grammar_heatmap_status_listened
                                        } else {
                                            R.string.grammar_heatmap_status_to_listen
                                        },
                                    ),
                                    tint = if (isListened) muted else ink,
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = result.chapter.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isListened) FontWeight.Normal else FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = if (isListened) {
                                        stringResource(R.string.grammar_heatmap_status_listened)
                                    } else {
                                        stringResource(R.string.grammar_heatmap_status_to_listen)
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = muted,
                                )
                            }
                            IconButton(onClick = { onOpenChapter(result) }) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = stringResource(R.string.sasayaki_play),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
