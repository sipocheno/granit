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
internal fun KpiOverviewSection(
    report: AnalyticsReport,
    threshold: Double,
) {
    val palette = LocalGradePalette.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Главная карточка среднего балла + дельта к прошлому периоду
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Средний балл за период",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = report.overallAverage?.let(DateFormatting::formatAverage) ?: "—",
                        style = MaterialTheme.typography.displaySmall.tabular().copy(fontWeight = FontWeight.Bold),
                        color = palette.forAverage(report.overallAverage, threshold).content,
                    )
                    Text(
                        text = RussianPlural.grades(report.totalNumericGrades),
                        style = MaterialTheme.typography.bodySmall.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                report.averageDeltaVsPrevious?.let { delta ->
                    val up = delta >= 0.0
                    val bg = if (up) palette.five.container else palette.two.container
                    val fg = if (up) palette.five.content else palette.two.content
                    Surface(shape = RoundedCornerShape(14.dp), color = bg) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = if (up) Icons.AutoMirrored.Rounded.TrendingUp else Icons.AutoMirrored.Rounded.TrendingDown,
                                    contentDescription = null,
                                    tint = fg,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = signed(delta),
                                    style = MaterialTheme.typography.titleSmall.tabular().copy(fontWeight = FontWeight.Bold),
                                    color = fg,
                                )
                            }
                            report.previousPeriodLabel?.let { label ->
                                Text(
                                    text = "к $label",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = fg.copy(alpha = 0.85f),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Сетка 2×2 мини-KPI
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            MiniKpiTile(
                label = "Качество знаний",
                value = formatPercent(report.weightedQualityPercent),
                subtitle = "доля 4 и 5",
                accentColor = palette.five.content,
                modifier = Modifier.weight(1f),
            )
            MiniKpiTile(
                label = "Успеваемость",
                value = formatPercent(report.successPercent),
                subtitle = "без двоек",
                accentColor = palette.four.content,
                modifier = Modifier.weight(1f),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            MiniKpiTile(
                label = "Посещаемость",
                value = formatPercent(report.attendancePercent),
                subtitle = RussianPlural.absences(report.absencesCount),
                accentColor = palette.absence.content,
                modifier = Modifier.weight(1f),
            )
            MiniKpiTile(
                label = "Выполнение ДЗ",
                value = formatPercent(report.homeworkCompletionPercent),
                subtitle = "${report.completedHomework} из ${report.totalHomework}",
                accentColor = palette.remark.content,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
internal fun MiniKpiTile(
    label: String,
    value: String,
    subtitle: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall.tabular().copy(fontWeight = FontWeight.Bold),
                color = accentColor,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall.tabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun StreaksCard(report: AnalyticsReport) {
    val palette = LocalGradePalette.current
    AnalyticsCard(title = "Серии и рекорды") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = palette.five.container.copy(alpha = 0.65f),
                modifier = Modifier.weight(1f),
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(Icons.Rounded.LocalFireDepartment, contentDescription = null, tint = palette.five.content, modifier = Modifier.size(16.dp))
                        Text("Текущая серия 4–5", style = MaterialTheme.typography.labelSmall, color = palette.five.content)
                    }
                    Text(
                        text = RussianPlural.grades(report.currentGoodStreak),
                        style = MaterialTheme.typography.titleMedium.tabular().copy(fontWeight = FontWeight.Bold),
                        color = palette.five.content,
                    )
                    Text(
                        text = "Рекорд: ${report.bestGoodStreak}",
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = palette.five.content.copy(alpha = 0.85f),
                    )
                }
            }
            report.periodBestDayLabel?.let { dayLabel ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = palette.four.container.copy(alpha = 0.65f),
                    modifier = Modifier.weight(1f),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Лучший день", style = MaterialTheme.typography.labelSmall, color = palette.four.content)
                        Text(
                            text = dayLabel,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = palette.four.content,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = RussianPlural.fives(report.periodBestDayCount),
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = palette.four.content.copy(alpha = 0.85f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun DistributionCard(
    title: String,
    distribution: GradeDistribution,
) {
    val palette = LocalGradePalette.current
    AnalyticsCard(title = title) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(modifier = Modifier.size(104.dp), contentAlignment = Alignment.Center) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val stroke = 16.dp.toPx()
                    val total = distribution.total.coerceAtLeast(1).toFloat()
                    val segments = listOf(
                        distribution.count5 to palette.five.content,
                        distribution.count4 to palette.four.content,
                        distribution.count3 to palette.three.content,
                        distribution.count2 to palette.two.content,
                    )
                    var start = -90f
                    segments.forEach { (count, color) ->
                        if (count > 0) {
                            val sweep = count / total * 360f
                            drawArc(
                                color = color,
                                startAngle = start,
                                sweepAngle = (sweep - 2f).coerceAtLeast(1f),
                                useCenter = false,
                                style = Stroke(width = stroke, cap = StrokeCap.Butt),
                                topLeft = Offset(stroke / 2, stroke / 2),
                                size = Size(size.width - stroke, size.height - stroke),
                            )
                            start += sweep
                        }
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = distribution.total.toString(),
                        style = MaterialTheme.typography.titleLarge.tabular().copy(fontWeight = FontWeight.Bold),
                    )
                    Text(
                        text = "всего",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                DistributionBarsOnly(distribution)
            }
        }
    }
}


@Composable
internal fun WeightedVsSimpleCard(
    weighted: Double,
    simple: Double,
    threshold: Double,
) {
    val palette = LocalGradePalette.current
    val diff = weighted - simple
    AnalyticsCard(title = "Влияние коэффициентов") {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = DateFormatting.formatAverage(weighted),
                    style = MaterialTheme.typography.headlineSmall.tabular().copy(fontWeight = FontWeight.Bold),
                    color = palette.forAverage(weighted, threshold).content,
                )
                Text("С весами", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = DateFormatting.formatAverage(simple),
                    style = MaterialTheme.typography.headlineSmall.tabular().copy(fontWeight = FontWeight.Bold),
                    color = palette.forAverage(simple, threshold).content,
                )
                Text("Без весов", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = signed(diff),
                    style = MaterialTheme.typography.headlineSmall.tabular().copy(fontWeight = FontWeight.Bold),
                    color = if (diff >= 0.0) palette.five.content else palette.two.content,
                )
                Text("Разница", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

internal enum class HeatmapMode(val label: String) {
    GRADES("Оценки"),
    ABSENCES("Пропуски"),
    REMARKS("Замечания"),
}


@Composable
internal fun InteractiveTrendCard(
    points: List<AveragePoint>,
    threshold: Double,
) {
    val palette = LocalGradePalette.current
    var selectedIndex by remember(points) { mutableStateOf<Int?>(null) }
    val activePoint = selectedIndex?.let { points.getOrNull(it) }

    AnalyticsCard(title = "Динамика среднего балла") {
        val headerText = if (activePoint != null) {
            "${DateFormatting.dayMonthShort(activePoint.date)} · оценка ${activePoint.gradeValue} · средний ${DateFormatting.formatAverage(activePoint.average)}"
        } else {
            "Нажмите или проведите по графику для деталей"
        }
        Text(
            text = headerText,
            style = MaterialTheme.typography.labelMedium.tabular().copy(
                fontWeight = if (activePoint != null) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = if (activePoint != null) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
        TrendLineChart(
            points = points,
            selectedIndex = selectedIndex,
            onSelectIndex = { selectedIndex = it },
            lineColor = MaterialTheme.colorScheme.primary,
            threshold = threshold,
            thresholdColor = palette.five.content.copy(alpha = 0.5f),
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp),
        )
        val first = points.first().average
        val last = points.last().average
        val diff = last - first
        Text(
            text = "Старт: ${DateFormatting.formatAverage(first)}  →  Сейчас: ${DateFormatting.formatAverage(last)}  (${signed(diff)})",
            style = MaterialTheme.typography.bodySmall.tabular(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun TrendLineChart(
    points: List<AveragePoint>,
    selectedIndex: Int?,
    onSelectIndex: (Int?) -> Unit,
    lineColor: Color,
    threshold: Double,
    thresholdColor: Color,
    modifier: Modifier = Modifier,
) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
    Canvas(
        modifier = modifier
            .pointerInput(points) {
                fun pick(x: Float) {
                    if (points.size < 2) return
                    val stepX = size.width.toFloat() / (points.size - 1)
                    val idx = (x / stepX).roundToInt().coerceIn(0, points.lastIndex)
                    onSelectIndex(idx)
                }
                detectTapGestures { offset -> pick(offset.x) }
            }
            .pointerInput(points) {
                detectHorizontalDragGestures { change, _ ->
                    if (points.size < 2) return@detectHorizontalDragGestures
                    val stepX = size.width.toFloat() / (points.size - 1)
                    val idx = (change.position.x / stepX).roundToInt().coerceIn(0, points.lastIndex)
                    onSelectIndex(idx)
                }
            },
    ) {
        val w = size.width
        val h = size.height
        val minY = 2.0f
        val maxY = 5.0f
        val padH = 12.dp.toPx()
        val usableH = h - padH * 2

        fun yFor(v: Double): Float {
            val norm = ((v.toFloat() - minY) / (maxY - minY)).coerceIn(0f, 1f)
            return padH + (1f - norm) * usableH
        }

        // Сетка 2..5
        listOf(2.0, 3.0, 4.0, 5.0).forEach { level ->
            val y = yFor(level)
            drawLine(color = gridColor, start = Offset(0f, y), end = Offset(w, y), strokeWidth = 1.dp.toPx())
        }

        // Пунктирная линия порога пятёрки
        val ty = yFor(threshold)
        drawLine(
            color = thresholdColor,
            start = Offset(0f, ty),
            end = Offset(w, ty),
            strokeWidth = 1.5.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f),
        )

        val stepX = if (points.size > 1) w / (points.size - 1) else 0f
        val path = Path()
        points.forEachIndexed { idx, pt ->
            val x = idx * stepX
            val y = yFor(pt.average)
            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path = path, color = lineColor, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))

        if (points.size <= 35) {
            points.forEachIndexed { idx, pt ->
                drawCircle(color = lineColor, radius = 3.dp.toPx(), center = Offset(idx * stepX, yFor(pt.average)))
            }
        }

        selectedIndex?.let { idx ->
            val pt = points.getOrNull(idx) ?: return@let
            val sx = idx * stepX
            val sy = yFor(pt.average)
            drawLine(
                color = lineColor.copy(alpha = 0.45f),
                start = Offset(sx, 0f),
                end = Offset(sx, h),
                strokeWidth = 1.5.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f),
            )
            drawCircle(color = lineColor, radius = 6.dp.toPx(), center = Offset(sx, sy))
            drawCircle(color = Color.White, radius = 2.5.dp.toPx(), center = Offset(sx, sy))
        }
    }
}

