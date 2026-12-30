package ru.granit.diary.feature.analytics

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.granit.diary.core.model.calculator.BorderStatus
import ru.granit.diary.core.model.calculator.RussianPlural
import ru.granit.diary.core.model.calculator.SubjectAnalytics
import ru.granit.diary.core.model.calculator.SubjectTrendSeries
import ru.granit.diary.core.model.calculator.UpgradeLever
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import ru.granit.diary.data.DateFormatting
import ru.granit.diary.ui.components.AverageBadge
import ru.granit.diary.ui.theme.LocalGradePalette
import ru.granit.diary.ui.theme.tabular


@Composable
internal fun SubjectRankingCard(
    title: String,
    items: List<SubjectAnalytics>,
    threshold: Double,
    onClick: (SubjectAnalytics) -> Unit,
) {
    AnalyticsCard(title = title) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items.forEachIndexed { index, item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onClick(item) }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "${index + 1}.",
                        style = MaterialTheme.typography.labelLarge.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(20.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.subjectName,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = RussianPlural.grades(item.gradesCount),
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    AverageBadge(average = item.average, threshold = threshold)
                }
            }
        }
    }
}

@Composable
internal fun BorderlineSubjectsCard(
    items: List<SubjectAnalytics>,
    threshold: Double,
    onClick: (SubjectAnalytics) -> Unit,
) {
    val palette = LocalGradePalette.current
    AnalyticsCard(title = "Пограничные предметы") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items.forEach { item ->
                val isChance = item.borderStatus == BorderStatus.CHANCE_UP
                val color = if (isChance) palette.five.content else palette.two.content
                val statusLabel = if (isChance) "Шанс выше" else "Риск ниже"
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onClick(item) }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = if (isChance) Icons.AutoMirrored.Rounded.TrendingUp else Icons.AutoMirrored.Rounded.TrendingDown,
                        contentDescription = null,
                        tint = color,
                        modifier = Modifier.size(18.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.subjectName,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "$statusLabel · до порога ${item.deltaToThreshold?.let { String.format(RU, "%.2f", it) } ?: "—"}",
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = color,
                        )
                    }
                    AverageBadge(average = item.average, threshold = threshold)
                }
            }
        }
    }
}


@Composable
internal fun UpgradeLeversCard(
    levers: List<UpgradeLever>,
    threshold: Double,
    onClick: (UpgradeLever) -> Unit,
) {
    val palette = LocalGradePalette.current
    AnalyticsCard(title = "Быстрее всего поднять итог") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            levers.forEach { lever ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onClick(lever) }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = lever.subjectName,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "До ${lever.targetGrade}: +${RussianPlural.fives(lever.neededFives)}",
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = palette.five.content,
                        )
                    }
                    AverageBadge(average = lever.currentAverage, threshold = threshold)
                }
            }
        }
    }
}

@Composable
internal fun SubjectComparisonCard(
    series: List<SubjectTrendSeries>,
    threshold: Double,
) {
    val palette = LocalGradePalette.current
    val paletteColors = listOf(palette.five.content, palette.four.content, palette.remark.content)
    var selectedIds by remember(series) {
        mutableStateOf(series.take(2).map { it.subjectId })
    }
    val activeSeries = series.filter { it.subjectId in selectedIds }

    AnalyticsCard(title = "Сравнение предметов") {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(series.take(10), key = { it.subjectId }) { s ->
                val idx = selectedIds.indexOf(s.subjectId)
                val isSelected = idx >= 0
                FilterChip(
                    selected = isSelected,
                    onClick = {
                        selectedIds = if (isSelected) {
                            selectedIds - s.subjectId
                        } else if (selectedIds.size < 3) {
                            selectedIds + s.subjectId
                        } else {
                            selectedIds.drop(1) + s.subjectId
                        }
                    },
                    label = { Text(s.subjectName.take(18), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
        }
        val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
        val thresholdColor = palette.five.content.copy(alpha = 0.35f)
        if (activeSeries.isNotEmpty()) {
            val thresholdDash = remember { PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f) }
            val reusablePath = remember { Path() }
            val comparisonDesc = remember(activeSeries) {
                "Сравнение трендов: " + activeSeries.joinToString("; ") { s ->
                    val first = DateFormatting.formatAverage(s.points.first().average)
                    val last = DateFormatting.formatAverage(s.points.last().average)
                    "${s.subjectName} с $first до $last"
                }
            }
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .semantics { contentDescription = comparisonDesc },
            ) {
                val w = size.width
                val h = size.height
                val minY = if (activeSeries.any { s -> s.points.any { it.average < 2.0 || it.gradeValue == 1 } }) 1.0f else 2.0f
                val maxY = 5.0f
                val padH = 10.dp.toPx()
                val usableH = h - padH * 2
                fun yFor(v: Double): Float {
                    val norm = ((v.toFloat() - minY) / (maxY - minY)).coerceIn(0f, 1f)
                    return padH + (1f - norm) * usableH
                }
                for (level in minY.toInt()..5) {
                    val ly = yFor(level.toDouble())
                    drawLine(gridColor, Offset(0f, ly), Offset(w, ly), strokeWidth = 1.dp.toPx())
                }
                drawLine(
                    thresholdColor,
                    Offset(0f, yFor(threshold)),
                    Offset(w, yFor(threshold)),
                    strokeWidth = 1.2.dp.toPx(),
                    pathEffect = thresholdDash,
                )
                activeSeries.forEachIndexed { sIdx, item ->
                    val color = paletteColors[sIdx % paletteColors.size]
                    val pts = item.points
                    val stepX = if (pts.size > 1) w / (pts.size - 1) else 0f
                    reusablePath.reset()
                    pts.forEachIndexed { i, p ->
                        val x = i * stepX
                        val y = yFor(p.average)
                        if (i == 0) reusablePath.moveTo(x, y) else reusablePath.lineTo(x, y)
                    }
                    drawPath(reusablePath, color, style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round))
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                activeSeries.forEachIndexed { sIdx, item ->
                    val color = paletteColors[sIdx % paletteColors.size]
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(color))
                        Text(
                            text = "${item.subjectName}: ${DateFormatting.formatAverage(item.points.last().average)}",
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

