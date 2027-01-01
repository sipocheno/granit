package ru.granit.diary.feature.analytics

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.granit.diary.core.model.calculator.DailyActivityPoint
import ru.granit.diary.core.model.calculator.MonthAnalytics
import ru.granit.diary.core.model.calculator.RussianPlural
import ru.granit.diary.core.model.calculator.WeekdayAnalytics
import ru.granit.diary.data.DateFormatting
import ru.granit.diary.ui.components.AverageBadge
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
    val lastDay = if (activity.any { it.date.dayOfWeek == java.time.DayOfWeek.SUNDAY }) 6 else 5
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
                    for (dayOffset in 0..lastDay) {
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
                                .size(32.dp)
                                .semantics { contentDescription = "${DateFormatting.weekdayAndDate(date)}, ${mode.label}: $value" }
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

