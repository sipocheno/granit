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
internal fun WeekdaysCard(
    weekdays: List<WeekdayAnalytics>,
    threshold: Double,
) {
    val palette = LocalGradePalette.current
    val maxLessons = (weekdays.maxOfOrNull { it.lessonsCount } ?: 1).coerceAtLeast(1)
    AnalyticsCard(title = "По дням недели") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            weekdays.forEach { day ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = day.shortLabel,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        modifier = Modifier.width(30.dp),
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(10.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                    ) {
                        if (day.lessonsCount > 0) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth((day.lessonsCount.toFloat() / maxLessons).coerceIn(0.05f, 1f))
                                    .clip(CircleShape)
                                    .background(palette.forAverage(day.averageGrade, threshold).content.copy(alpha = 0.85f)),
                            )
                        }
                    }
                    Text(
                        text = day.averageGrade?.let(DateFormatting::formatAverage) ?: "—",
                        style = MaterialTheme.typography.labelMedium.tabular().copy(fontWeight = FontWeight.Bold),
                        color = palette.forAverage(day.averageGrade, threshold).content,
                        modifier = Modifier.width(36.dp),
                    )
                    Text(
                        text = "н:${day.absencesCount}",
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = palette.absence.content,
                        modifier = Modifier.width(34.dp),
                    )
                    Text(
                        text = "!:${day.remarksCount}",
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = palette.remark.content,
                        modifier = Modifier.width(30.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun MonthsCard(
    months: List<MonthAnalytics>,
    threshold: Double,
) {
    val palette = LocalGradePalette.current
    AnalyticsCard(title = "По месяцам") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            months.forEach { month ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = month.label,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = RussianPlural.grades(month.gradesCount),
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (month.absencesCount > 0) {
                        Text(
                            text = "н:${month.absencesCount}",
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = palette.absence.content,
                        )
                    }
                    AverageBadge(average = month.average, threshold = threshold)
                }
            }
        }
    }
}


@Composable
internal fun ActivityHeatmapCard(activity: List<DailyActivityPoint>) {
    val palette = LocalGradePalette.current
    var mode by remember { mutableStateOf(HeatmapMode.GRADES) }
    val activityByDate = remember(activity) { activity.associateBy { it.date } }
    val startMonday = remember(activity) {
        val minDate = activity.minOf { it.date }
        DateFormatting.mondayOf(minDate)
    }
    val endDate = remember(activity) { activity.maxOf { it.date } }
    val weeks = remember(startMonday, endDate) {
        val list = mutableListOf<java.time.LocalDate>()
        var w = startMonday
        while (!w.isAfter(endDate)) {
            list.add(w)
            w = w.plusWeeks(1)
        }
        list
    }
    val accent = when (mode) {
        HeatmapMode.GRADES -> palette.five.content
        HeatmapMode.ABSENCES -> palette.absence.content
        HeatmapMode.REMARKS -> palette.remark.content
    }
    val emptyColor = MaterialTheme.colorScheme.surfaceContainerHighest
    var selectedDate by remember { mutableStateOf<java.time.LocalDate?>(null) }

    AnalyticsCard(title = "Тепловая карта активности") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HeatmapMode.entries.forEach { m ->
                FilterChip(
                    selected = mode == m,
                    onClick = {
                        mode = m
                        selectedDate = null
                    },
                    label = { Text(m.label, maxLines = 1) },
                )
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            items(weeks, key = { it.toEpochDay() }) { monday ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (dayOffset in 0..5) {
                        val date = monday.plusDays(dayOffset.toLong())
                        val pt = activityByDate[date]
                        val value = when (mode) {
                            HeatmapMode.GRADES -> pt?.gradesCount ?: 0
                            HeatmapMode.ABSENCES -> pt?.absencesCount ?: 0
                            HeatmapMode.REMARKS -> pt?.remarksCount ?: 0
                        }
                        val cellColor = when {
                            date.isAfter(endDate) -> Color.Transparent
                            value <= 0 -> emptyColor
                            value == 1 -> accent.copy(alpha = 0.35f)
                            value == 2 -> accent.copy(alpha = 0.58f)
                            value == 3 -> accent.copy(alpha = 0.80f)
                            else -> accent
                        }
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(cellColor)
                                .then(
                                    if (!date.isAfter(endDate)) {
                                        Modifier.clickable { selectedDate = date }
                                    } else {
                                        Modifier
                                    },
                                ),
                        )
                    }
                }
            }
        }
        val picked = selectedDate
        val selPt = picked?.let { activityByDate[it] }
        val infoText = if (picked != null) {
            val count = when (mode) {
                HeatmapMode.GRADES -> RussianPlural.grades(selPt?.gradesCount ?: 0)
                HeatmapMode.ABSENCES -> RussianPlural.absences(selPt?.absencesCount ?: 0)
                HeatmapMode.REMARKS -> RussianPlural.remarks(selPt?.remarksCount ?: 0)
            }
            "${DateFormatting.dayMonthShort(picked)}: $count"
        } else {
            "Нажмите на клетку, чтобы увидеть день"
        }
        Text(
            text = infoText,
            style = MaterialTheme.typography.bodySmall.tabular(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

