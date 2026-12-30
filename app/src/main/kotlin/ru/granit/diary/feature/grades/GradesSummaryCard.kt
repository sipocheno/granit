package ru.granit.diary.feature.grades

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ru.granit.diary.R
import ru.granit.diary.core.model.calculator.GradeDistribution
import ru.granit.diary.core.model.calculator.RussianPlural
import ru.granit.diary.data.DateFormatting
import ru.granit.diary.ui.components.EmptyStateCard
import ru.granit.diary.ui.theme.LocalGradePalette
import ru.granit.diary.ui.theme.tabular

@Composable
internal fun HonorRollForecastCard(
    forecast: HonorRollForecast,
) {
    val palette = LocalGradePalette.current
    val (headline, badgeColor) = when {
        forecast.isExcellentTrack -> "Идёте на отличника" to palette.five
        forecast.isGoodTrack -> "Идёте на хорошиста" to palette.four
        forecast.borderlineToFour > 0 -> "Есть шанс выйти без троек" to palette.three
        else -> "Прогноз четверти по предметам" to palette.neutral
    }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = headline,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = badgeColor.content,
                )
                Text(
                    text = "${forecast.totalSubjects} предм.",
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "5: ${forecast.projectedFives}",
                    style = MaterialTheme.typography.labelMedium.tabular().copy(fontWeight = FontWeight.SemiBold),
                    color = palette.five.content,
                )
                Text(
                    text = "4: ${forecast.projectedFours}",
                    style = MaterialTheme.typography.labelMedium.tabular().copy(fontWeight = FontWeight.SemiBold),
                    color = palette.four.content,
                )
                if (forecast.projectedThreesOrLess > 0) {
                    Text(
                        text = "≤3: ${forecast.projectedThreesOrLess}",
                        style = MaterialTheme.typography.labelMedium.tabular().copy(fontWeight = FontWeight.SemiBold),
                        color = palette.three.content,
                    )
                }
            }
            val hint = buildList {
                if (forecast.borderlineToFive > 0) add("рядом с «5»: ${forecast.borderlineToFive}")
                if (forecast.borderlineToFour > 0) add("рядом с «4»: ${forecast.borderlineToFour}")
            }.joinToString(" · ")
            if (hint.isNotBlank()) {
                Text(
                    text = "На границе — $hint",
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
internal fun GradesSummaryCard(
    average: Double?,
    threshold: Double,
    distribution: GradeDistribution,
) {
    val palette = LocalGradePalette.current
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.grades_average_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = if (average != null) DateFormatting.formatAverage(average) else "—",
                        style = MaterialTheme.typography.headlineLarge.tabular().copy(fontWeight = FontWeight.Bold),
                        color = palette.forAverage(average, threshold).content,
                    )
                }
                Text(
                    text = RussianPlural.grades(distribution.total),
                    style = MaterialTheme.typography.labelLarge.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (distribution.total > 0) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(RoundedCornerShape(5.dp)),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    val segments = buildList {
                        add(distribution.count5 to palette.five.content)
                        add(distribution.count4 to palette.four.content)
                        add(distribution.count3 to palette.three.content)
                        add(distribution.count2 to palette.two.content)
                        if (distribution.count1 > 0) add(distribution.count1 to palette.one.content)
                    }
                    segments.forEach { (count, color) ->
                        if (count > 0) {
                            Box(
                                modifier = Modifier
                                    .weight(count.toFloat())
                                    .fillMaxHeight()
                                    .background(color),
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    DistributionLegend("5", distribution.count5, palette.five.content)
                    DistributionLegend("4", distribution.count4, palette.four.content)
                    DistributionLegend("3", distribution.count3, palette.three.content)
                    DistributionLegend("2", distribution.count2, palette.two.content)
                    if (distribution.count1 > 0) {
                        DistributionLegend("1", distribution.count1, palette.one.content)
                    }
                }
            }
        }
    }
}

@Composable
private fun DistributionLegend(label: String, count: Int, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(color),
        )
        Text(
            text = "$label: $count",
            style = MaterialTheme.typography.labelSmall.tabular(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun EmptyGradesPlaceholder(
    isArchiveYear: Boolean = false,
    isRefreshing: Boolean = false,
) {
    if (isRefreshing) {
        EmptyStateCard(
            title = "Загрузка оценок…",
            modifier = Modifier.padding(vertical = 24.dp),
        )
        return
    }
    EmptyStateCard(
        title = stringResource(if (isArchiveYear) R.string.grades_archive_empty else R.string.grades_empty),
        modifier = Modifier.padding(vertical = 24.dp),
    )
}
