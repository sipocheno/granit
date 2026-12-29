package ru.granit.diary.feature.analytics

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import ru.granit.diary.R
import ru.granit.diary.core.model.calculator.AnalyticsReport
import ru.granit.diary.core.model.calculator.AttendanceCorrelation
import ru.granit.diary.core.model.calculator.AveragePoint
import ru.granit.diary.core.model.calculator.BorderStatus
import ru.granit.diary.core.model.calculator.DailyActivityPoint
import ru.granit.diary.core.model.calculator.GradeCalculator
import ru.granit.diary.core.model.calculator.GradeDistribution
import ru.granit.diary.core.model.calculator.HomeworkSubjectLoad
import ru.granit.diary.core.model.calculator.MonthAnalytics
import ru.granit.diary.core.model.calculator.RussianPlural
import ru.granit.diary.core.model.calculator.SubjectAnalytics
import ru.granit.diary.core.model.calculator.SubjectTrendSeries
import ru.granit.diary.core.model.calculator.UpgradeLever
import ru.granit.diary.core.model.calculator.WeekdayAnalytics
import ru.granit.diary.core.model.calculator.WorkTypeAnalytics
import ru.granit.diary.data.DateFormatting
import ru.granit.diary.ui.components.AverageBadge
import ru.granit.diary.ui.components.PeriodChipsRow
import ru.granit.diary.ui.components.StatusBanner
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
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp),
            ) {
                val w = size.width
                val h = size.height
                val minY = 2.0f
                val maxY = 5.0f
                val padH = 10.dp.toPx()
                val usableH = h - padH * 2
                fun yFor(v: Double): Float {
                    val norm = ((v.toFloat() - minY) / (maxY - minY)).coerceIn(0f, 1f)
                    return padH + (1f - norm) * usableH
                }
                listOf(2.0, 3.0, 4.0, 5.0).forEach { level ->
                    drawLine(gridColor, Offset(0f, yFor(level)), Offset(w, yFor(level)), strokeWidth = 1.dp.toPx())
                }
                drawLine(
                    thresholdColor,
                    Offset(0f, yFor(threshold)),
                    Offset(w, yFor(threshold)),
                    strokeWidth = 1.2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f),
                )
                activeSeries.forEachIndexed { sIdx, item ->
                    val color = paletteColors[sIdx % paletteColors.size]
                    val pts = item.points
                    val stepX = if (pts.size > 1) w / (pts.size - 1) else 0f
                    val path = Path()
                    pts.forEachIndexed { i, p ->
                        val x = i * stepX
                        val y = yFor(p.average)
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(path, color, style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round))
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

