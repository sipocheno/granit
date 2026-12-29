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
internal fun AttendanceAnalyticsCard(report: AnalyticsReport) {
    val palette = LocalGradePalette.current
    AnalyticsCard(title = "Посещаемость и замечания") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            AttendanceMetric("Пропуски", report.absencesCount, palette.absence.content)
            AttendanceMetric("Опоздания", report.latesCount, palette.late.content)
            AttendanceMetric("Замечания", report.remarksCount, palette.remark.content)
        }
    }
}

@Composable
internal fun AttendanceMetric(label: String, count: Int, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.headlineMedium.tabular().copy(fontWeight = FontWeight.Bold),
            color = color,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}


@Composable
internal fun WorkTypesCard(
    items: List<WorkTypeAnalytics>,
    threshold: Double,
) {
    AnalyticsCard(title = "По типам работ") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items.forEach { item ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.workType,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = RussianPlural.grades(item.count),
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
internal fun CountBySubjectCard(
    title: String,
    items: List<Pair<String, Int>>,
    barColor: Color,
    bgColor: Color,
) {
    val maxCount = (items.maxOfOrNull { it.second } ?: 1).coerceAtLeast(1)
    AnalyticsCard(title = title) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items.forEach { (name, count) ->
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = name,
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = count.toString(),
                            style = MaterialTheme.typography.labelMedium.tabular().copy(fontWeight = FontWeight.Bold),
                            color = barColor,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(CircleShape)
                            .background(bgColor.copy(alpha = 0.55f)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth((count.toFloat() / maxCount).coerceIn(0.04f, 1f))
                                .clip(CircleShape)
                                .background(barColor),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun HomeworkAnalyticsCard(report: AnalyticsReport) {
    val palette = LocalGradePalette.current
    AnalyticsCard(title = "Домашние задания") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            AttendanceMetric("Всего", report.totalHomework, MaterialTheme.colorScheme.onSurface)
            AttendanceMetric("Сделано", report.completedHomework, palette.five.content)
            AttendanceMetric("Личных", report.personalHomeworkCount, palette.four.content)
        }
        if (report.topHomeworkSubjects.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Самые нагруженные предметы",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            report.topHomeworkSubjects.forEach { hw -> HomeworkLoadRow(hw) }
        }
    }
}

@Composable
internal fun HomeworkLoadRow(hw: HomeworkSubjectLoad) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = hw.subjectName,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "${hw.completed}/${hw.total}",
            style = MaterialTheme.typography.labelSmall.tabular().copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}


@Composable
internal fun AttendanceCorrelationCard(
    corr: AttendanceCorrelation,
    threshold: Double,
) {
    val palette = LocalGradePalette.current
    AnalyticsCard(title = "Влияние пропусков на оценки") {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = corr.avgAfterAbsence?.let(DateFormatting::formatAverage) ?: "—",
                    style = MaterialTheme.typography.headlineSmall.tabular().copy(fontWeight = FontWeight.Bold),
                    color = palette.forAverage(corr.avgAfterAbsence, threshold).content,
                )
                Text("После пропуска", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(RussianPlural.grades(corr.countAfterAbsence), style = MaterialTheme.typography.labelSmall.tabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = corr.avgWithoutAbsence?.let(DateFormatting::formatAverage) ?: "—",
                    style = MaterialTheme.typography.headlineSmall.tabular().copy(fontWeight = FontWeight.Bold),
                    color = palette.forAverage(corr.avgWithoutAbsence, threshold).content,
                )
                Text("Без пропуска", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(RussianPlural.grades(corr.countWithoutAbsence), style = MaterialTheme.typography.labelSmall.tabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

