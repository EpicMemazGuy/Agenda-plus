package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingFlat
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.GradeItem
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.abs
import kotlin.math.round

data class GradeTrendPoint(
    val grade: GradeItem,
    val cumulativeAverage: Double,
    val label: String,
    val deltaFromPrevAvg: Double?
)

data class SubjectGradeTrend(
    val points: List<GradeTrendPoint>,
    val latestDelta: Double?,
    val currentAverage: Double,
    val previousAverage: Double?
)

fun computeSubjectGradeTrend(grades: List<GradeItem>): SubjectGradeTrend {
    if (grades.isEmpty()) {
        return SubjectGradeTrend(
            points = emptyList(),
            latestDelta = null,
            currentAverage = 0.0,
            previousAverage = null
        )
    }

    val isoParser = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val euParser = SimpleDateFormat("dd-MM-yyyy", Locale.US)

    fun parseSortableTimestamp(raw: String, fallbackIdx: Int): Long {
        val trimmed = raw.trim().take(10)
        val parsed = runCatching { isoParser.parse(trimmed) }.getOrNull()
            ?: runCatching { euParser.parse(trimmed) }.getOrNull()
        return parsed?.time ?: (fallbackIdx.toLong() * 86_400_000L)
    }

    val chronological = grades
        .mapIndexed { idx, item -> Triple(parseSortableTimestamp(item.date, idx), item.period, idx to item) }
        .sortedWith(compareBy({ it.first }, { it.second }, { it.third.first }))
        .map { it.third.second }

    var runningWeightedSum = 0.0
    var runningWeight = 0.0
    var prevRoundedAvg: Double? = null
    val points = mutableListOf<GradeTrendPoint>()

    chronological.forEachIndexed { idx, grade ->
        val safeWeight = grade.weight.coerceAtLeast(0.1)
        runningWeightedSum += grade.score * safeWeight
        runningWeight += safeWeight
        val rawAvg = runningWeightedSum / runningWeight
        val roundedAvg = round(rawAvg * 10.0) / 10.0
        val delta = prevRoundedAvg?.let { round((roundedAvg - it) * 10.0) / 10.0 }
        points.add(
            GradeTrendPoint(
                grade = grade,
                cumulativeAverage = rawAvg.coerceIn(1.0, 10.0),
                label = if (grade.date.length >= 10) grade.date.substring(5, 10) else "#${idx + 1}",
                deltaFromPrevAvg = delta
            )
        )
        prevRoundedAvg = roundedAvg
    }

    val currentAvg = round((runningWeightedSum / runningWeight) * 10.0) / 10.0
    val prevAvg = if (chronological.size >= 2) {
        val withoutLast = chronological.dropLast(1)
        val wSum = withoutLast.sumOf { it.weight.coerceAtLeast(0.1) }.coerceAtLeast(0.1)
        val sSum = withoutLast.sumOf { it.score * it.weight.coerceAtLeast(0.1) }
        round((sSum / wSum) * 10.0) / 10.0
    } else null
    val latestDelta = prevAvg?.let { round((currentAvg - it) * 10.0) / 10.0 }

    return SubjectGradeTrend(
        points = points,
        latestDelta = latestDelta,
        currentAverage = currentAvg,
        previousAverage = prevAvg
    )
}

@Composable
fun SubjectGradeTrendCard(
    subjectCode: String,
    grades: List<GradeItem>,
    targetGoal: Double,
    onTargetGoalChange: ((Double) -> Unit)? = null,
    primaryTextColor: Color = MaterialTheme.colorScheme.onSurface,
    secondaryTextColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    onColoredBackground: Boolean = false,
    modifier: Modifier = Modifier
) {
    val haptics = rememberAgendaHaptics()
    val trend = remember(grades) { computeSubjectGradeTrend(grades) }
    val primaryColor = if (onColoredBackground) Color.White else MaterialTheme.colorScheme.primary
    val errorColor = if (onColoredBackground) Color(0xFFFFD6D6) else MaterialTheme.colorScheme.error
    val gridColor = if (onColoredBackground) Color.White.copy(alpha = 0.20f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    val targetLineColor = if (onColoredBackground) Color(0xFFFDE047) else Color(0xFFF59E0B)

    val delta = trend.latestDelta
    val trendIcon = when {
        delta == null || abs(delta) < 0.05 -> Icons.AutoMirrored.Filled.TrendingFlat
        delta > 0 -> Icons.AutoMirrored.Filled.TrendingUp
        else -> Icons.AutoMirrored.Filled.TrendingDown
    }
    val deltaLabel = when {
        delta == null -> "1e cijfer"
        delta > 0.05 -> "+${String.format(Locale.US, "%.1f", delta)} omhoog"
        delta < -0.05 -> "${String.format(Locale.US, "%.1f", delta)} omlaag"
        else -> "Stabiel"
    }
    val isNegativeDelta = delta != null && delta < -0.05

    Surface(
        shape = appInnerCardShape(standard = 16.dp, nothing = 16.dp),
        color = if (onColoredBackground) {
            Color.Black.copy(alpha = 0.22f)
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        modifier = modifier
            .fillMaxWidth()
            .testTag("grade_trend_card_$subjectCode")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = trendIcon,
                        contentDescription = null,
                        tint = if (isNegativeDelta) errorColor else primaryColor,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Cijferverloop",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = primaryTextColor
                    )
                }

                OneUiPillBadge(
                    text = deltaLabel,
                    isError = isNegativeDelta,
                    containerColor = if (onColoredBackground) Color.White.copy(alpha = 0.22f) else null,
                    contentColor = if (onColoredBackground) Color.White else null
                )
            }

            if (trend.points.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(132.dp)
                        .testTag("grade_trend_canvas_$subjectCode")
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val padLeft = 10.dp.toPx()
                        val padRight = 10.dp.toPx()
                        val padTop = 10.dp.toPx()
                        val padBottom = 10.dp.toPx()
                        val plotW = (size.width - padLeft - padRight).coerceAtLeast(1f)
                        val plotH = (size.height - padTop - padBottom).coerceAtLeast(1f)

                        fun yForScore(score: Double): Float {
                            val normalized = ((score.coerceIn(1.0, 10.0) - 1.0) / 9.0).toFloat()
                            return padTop + plotH * (1f - normalized)
                        }

                        // Horizontal reference grid: 5.5 passing + 8.0 good
                        val dashEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                        listOf(5.5, 8.0).forEach { ref ->
                            val y = yForScore(ref)
                            drawLine(
                                color = gridColor,
                                start = Offset(padLeft, y),
                                end = Offset(padLeft + plotW, y),
                                strokeWidth = 1.dp.toPx(),
                                pathEffect = dashEffect
                            )
                        }

                        // Custom target goal line
                        val goalY = yForScore(targetGoal)
                        drawLine(
                            color = targetLineColor,
                            start = Offset(padLeft, goalY),
                            end = Offset(padLeft + plotW, goalY),
                            strokeWidth = 1.8.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 8f), 0f)
                        )

                        val pts = trend.points
                        val coords = pts.mapIndexed { idx, pt ->
                            val x = if (pts.size == 1) {
                                padLeft + plotW * 0.5f
                            } else {
                                padLeft + (idx.toFloat() / (pts.size - 1).toFloat()) * plotW
                            }
                            Offset(x, yForScore(pt.cumulativeAverage)) to Offset(x, yForScore(pt.grade.score))
                        }

                        // Fill area under cumulative average curve
                        if (coords.size >= 2) {
                            val avgPath = Path().apply {
                                moveTo(coords.first().first.x, coords.first().first.y)
                                for (i in 1 until coords.size) {
                                    lineTo(coords[i].first.x, coords[i].first.y)
                                }
                            }
                            val fillPath = Path().apply {
                                addPath(avgPath)
                                lineTo(coords.last().first.x, padTop + plotH)
                                lineTo(coords.first().first.x, padTop + plotH)
                                close()
                            }
                            drawPath(
                                path = fillPath,
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        primaryColor.copy(alpha = 0.28f),
                                        primaryColor.copy(alpha = 0.02f)
                                    ),
                                    startY = padTop,
                                    endY = padTop + plotH
                                )
                            )
                            drawPath(
                                path = avgPath,
                                color = primaryColor,
                                style = Stroke(
                                    width = 2.6.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round
                                )
                            )
                        }

                        // Individual grade markers (vertical stem to avg + score dot)
                        coords.forEachIndexed { idx, (avgOffset, scoreOffset) ->
                            val gradeItem = pts[idx].grade
                            val dotColor = if (gradeItem.isPassing) primaryColor else errorColor
                            val isLast = idx == coords.lastIndex
                            drawLine(
                                color = dotColor.copy(alpha = 0.35f),
                                start = avgOffset,
                                end = scoreOffset,
                                strokeWidth = 1.dp.toPx()
                            )
                            if (isLast) {
                                drawCircle(
                                    color = dotColor.copy(alpha = 0.25f),
                                    radius = 8.dp.toPx(),
                                    center = scoreOffset
                                )
                            }
                            drawCircle(
                                color = dotColor,
                                radius = if (isLast) 4.5.dp.toPx() else 3.dp.toPx(),
                                center = scoreOffset
                            )
                            drawCircle(
                                color = primaryColor,
                                radius = if (isLast) 4.dp.toPx() else 2.5.dp.toPx(),
                                center = avgOffset
                            )
                        }
                    }
                }

                // Impact summary line
                val latestPoint = trend.points.last()
                val impactDescription = when {
                    delta == null -> "Eerste cijfer: ${latestPoint.grade.score} (${latestPoint.grade.description})."
                    delta > 0.05 -> "Laatste cijfer (${latestPoint.grade.score}) trok je gemiddelde +${String.format(Locale.US, "%.1f", delta)} omhoog."
                    delta < -0.05 -> "Laatste cijfer (${latestPoint.grade.score}) trok je gemiddelde ${String.format(Locale.US, "%.1f", delta)} omlaag."
                    else -> "Laatste cijfer (${latestPoint.grade.score}) hield je gemiddelde gelijk op ${trend.currentAverage}."
                }
                Text(
                    text = impactDescription,
                    style = MaterialTheme.typography.labelSmall,
                    color = secondaryTextColor
                )
                Text(
                    text = "Lijn = gewogen gemiddelde • Stippen = losse cijfers • Stippellijn = doel (${String.format(Locale.US, "%.1f", targetGoal)})",
                    style = MaterialTheme.typography.labelSmall,
                    color = secondaryTextColor.copy(alpha = 0.78f)
                )

                if (onTargetGoalChange != null) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.testTag("grade_goal_chips_$subjectCode")
                    ) {
                        val goals = listOf(5.5, 6.5, 7.0, 7.5, 8.0)
                        items(goals) { goal ->
                            FilterChip(
                                selected = abs(targetGoal - goal) < 0.05,
                                onClick = {
                                    haptics.tick()
                                    onTargetGoalChange(goal)
                                },
                                label = { Text("Doel $goal") }
                            )
                        }
                    }
                }
            }
        }
    }
}
