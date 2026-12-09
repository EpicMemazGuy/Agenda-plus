package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.screens.UpcomingTestEntry
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class ToetsweekWeekLoad(
    val weekNumber: Int,
    val weekKey: String,
    val rangeLabel: String,
    val totalTests: Int,
    val officialTests: Int,
    val dayCounts: Map<Int, Int>,
    val testsInWeek: List<UpcomingTestEntry>,
    val isOverloaded: Boolean
)

private val OFFICIAL_EXAM_BADGES = setOf("PW", "SO", "MO", "Toets", "Tentamen")

fun weekKeyForDateIso(dateIso: String): String? {
    if (dateIso.length != 10) return null
    val isoFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val date = runCatching { isoFmt.parse(dateIso) }.getOrNull() ?: return null
    val cal = Calendar.getInstance(Locale("nl", "NL")).apply {
        firstDayOfWeek = Calendar.MONDAY
        minimalDaysInFirstWeek = 4
        time = date
    }
    val week = cal.get(Calendar.WEEK_OF_YEAR)
    val weekYear = if (cal.get(Calendar.MONTH) == Calendar.DECEMBER && week == 1) {
        cal.get(Calendar.YEAR) + 1
    } else if (cal.get(Calendar.MONTH) == Calendar.JANUARY && week >= 52) {
        cal.get(Calendar.YEAR) - 1
    } else {
        cal.get(Calendar.YEAR)
    }
    return String.format(Locale.US, "%04d-W%02d", weekYear, week)
}

fun buildToetsweekScheduleLoad(
    tests: List<UpcomingTestEntry>,
    todayIsoOverride: String? = null,
    minWeeks: Int = 4
): List<ToetsweekWeekLoad> {
    val isoFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val shortFmt = SimpleDateFormat("d MMM", Locale("nl", "NL"))
    val todayDate = todayIsoOverride?.let { runCatching { isoFmt.parse(it) }.getOrNull() } ?: Date()

    val baseMonday = Calendar.getInstance(Locale("nl", "NL")).apply {
        firstDayOfWeek = Calendar.MONDAY
        minimalDaysInFirstWeek = 4
        time = todayDate
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        while (get(Calendar.DAY_OF_WEEK) != Calendar.MONDAY) {
            add(Calendar.DAY_OF_YEAR, -1)
        }
    }

    val testsByWeek = tests
        .filter { it.dateIso.length == 10 && it.dateIso != "9999-99-99" }
        .groupBy { weekKeyForDateIso(it.dateIso) }

    // Determine how many weeks to render (at least minWeeks, up to 6 if tests exist further ahead)
    val maxWeeks = 6
    var spanWeeks = minWeeks.coerceIn(1, maxWeeks)
    for (offset in minWeeks until maxWeeks) {
        val probe = (baseMonday.clone() as Calendar).apply { add(Calendar.WEEK_OF_YEAR, offset) }
        val key = weekKeyForDateIso(isoFmt.format(probe.time))
        if (!testsByWeek[key].isNullOrEmpty()) {
            spanWeeks = offset + 1
        }
    }

    return (0 until spanWeeks).map { offset ->
        val weekStart = (baseMonday.clone() as Calendar).apply {
            add(Calendar.WEEK_OF_YEAR, offset)
        }
        val weekEnd = (weekStart.clone() as Calendar).apply {
            add(Calendar.DAY_OF_YEAR, 4) // Mon..Fri school week display
        }
        val weekStartIso = isoFmt.format(weekStart.time)
        val weekKey = weekKeyForDateIso(weekStartIso) ?: "week_$offset"
        val weekNum = weekStart.get(Calendar.WEEK_OF_YEAR)
        val rangeLabel = "${shortFmt.format(weekStart.time)} - ${shortFmt.format(weekEnd.time)}"

        val weekTests = testsByWeek[weekKey].orEmpty()
        val dayCounts = mutableMapOf(1 to 0, 2 to 0, 3 to 0, 4 to 0, 5 to 0)
        weekTests.forEach { entry ->
            val parsed = runCatching { isoFmt.parse(entry.dateIso) }.getOrNull() ?: return@forEach
            val c = Calendar.getInstance(Locale("nl", "NL")).apply { time = parsed }
            val dayIdx = when (c.get(Calendar.DAY_OF_WEEK)) {
                Calendar.MONDAY -> 1
                Calendar.TUESDAY -> 2
                Calendar.WEDNESDAY -> 3
                Calendar.THURSDAY -> 4
                Calendar.FRIDAY -> 5
                else -> 5 // Weekend deadlines rolled into Friday cell for heat visibility
            }
            dayCounts[dayIdx] = (dayCounts[dayIdx] ?: 0) + 1
        }

        val officialCount = weekTests.count { it.typeBadge in OFFICIAL_EXAM_BADGES }
        val total = weekTests.size
        ToetsweekWeekLoad(
            weekNumber = weekNum,
            weekKey = weekKey,
            rangeLabel = rangeLabel,
            totalTests = total,
            officialTests = officialCount,
            dayCounts = dayCounts,
            testsInWeek = weekTests,
            isOverloaded = total >= 3
        )
    }
}

@Composable
fun ToetsweekHeatmapCard(
    tests: List<UpcomingTestEntry>,
    selectedWeekKey: String?,
    onSelectWeekKey: (String?) -> Unit,
    modifier: Modifier = Modifier,
    todayIsoOverride: String? = null
) {
    val haptics = rememberAgendaHaptics()
    val weeks = remember(tests, todayIsoOverride) {
        buildToetsweekScheduleLoad(tests, todayIsoOverride = todayIsoOverride)
    }
    val overloadedWeeks = remember(weeks) { weeks.filter { it.isOverloaded } }
    val windowsPhone = isWindowsPhone
    val cardShape = appCardShape(standard = 20.dp, nothing = 22.dp)

    Surface(
        shape = cardShape,
        color = appLiquidGlassContainerColor(MaterialTheme.colorScheme.surfaceContainerLow),
        border = nothingCardBorder(isAlert = overloadedWeeks.isNotEmpty()),
        modifier = modifier
            .fillMaxWidth()
            .testTag("toetsweek_heatmap_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (overloadedWeeks.isNotEmpty()) Icons.Default.LocalFireDepartment else Icons.Default.Timeline,
                        contentDescription = null,
                        tint = if (overloadedWeeks.isNotEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = if (windowsPhone) "toetsweek-modus" else "Toetsweek & Studiedruk",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "PW, SO & MO verdeling per schoolweek • Tik op een week om te filteren",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (selectedWeekKey != null) {
                    TextButton(
                        onClick = {
                            haptics.tick()
                            onSelectWeekKey(null)
                        },
                        modifier = Modifier.testTag("toetsweek_clear_filter_button")
                    ) {
                        Text("Alles")
                    }
                }
            }

            if (overloadedWeeks.isNotEmpty()) {
                Surface(
                    shape = appInnerCardShape(standard = 12.dp, nothing = 12.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("toetsweek_overload_warning")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.WarningAmber,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Drukke toetsweek: ${overloadedWeeks.joinToString(", ") { "Week ${it.weekNumber} (${it.totalTests} toetsen)" }}. Begin op tijd met leren!",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Day labels row (Ma Di Wo Do Vr)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Spacer(modifier = Modifier.width(104.dp))
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf("Ma", "Di", "Wo", "Do", "Vr").forEach { dayName ->
                        Text(
                            text = dayName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(64.dp))
            }

            weeks.forEach { week ->
                val isSelected = selectedWeekKey == week.weekKey
                val rowShape = appInnerCardShape(standard = 12.dp, nothing = 12.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(rowShape)
                        .background(
                            if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                            else Color.Transparent
                        )
                        .clickable {
                            haptics.tick()
                            onSelectWeekKey(if (isSelected) null else week.weekKey)
                        }
                        .padding(horizontal = 6.dp, vertical = 5.dp)
                        .testTag("toetsweek_row_${week.weekKey}"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.width(98.dp)) {
                        Text(
                            text = "Week ${week.weekNumber}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (week.isOverloaded) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = week.rangeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        for (day in 1..5) {
                            val count = week.dayCounts[day] ?: 0
                            val cellBg = when {
                                count >= 2 -> MaterialTheme.colorScheme.error
                                count == 1 && week.isOverloaded -> Color(0xFFF59E0B)
                                count == 1 -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.surfaceContainerHighest
                            }
                            val cellText = when {
                                count >= 2 -> MaterialTheme.colorScheme.onError
                                count == 1 && week.isOverloaded -> Color.Black
                                count == 1 -> MaterialTheme.colorScheme.onPrimary
                                else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                            }
                            Surface(
                                shape = appThumbnailShape(standard = 6.dp, nothing = 6.dp),
                                color = cellBg,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(26.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = if (count > 0) "$count" else "·",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = cellText
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Box(
                        modifier = Modifier.width(56.dp),
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        if (week.isOverloaded) {
                            OneUiPillBadge(text = "${week.totalTests} PIEK", isError = true)
                        } else {
                            Text(
                                text = "${week.totalTests}x",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (week.totalTests > 0) FontWeight.Bold else FontWeight.Normal,
                                color = if (week.totalTests > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}
