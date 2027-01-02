package ru.granit.diary.feature.analytics

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import ru.granit.diary.core.model.calculator.GradeDistribution
import ru.granit.diary.ui.theme.LocalGradePalette
import ru.granit.diary.ui.theme.tabular

internal val RU = Locale.forLanguageTag("ru-RU")

@Composable
internal fun AnalyticsCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            )
            content()
        }
    }
}


@Composable
internal fun DistributionBarsOnly(distribution: GradeDistribution) {
    val palette = LocalGradePalette.current
    val total = distribution.total.coerceAtLeast(1).toFloat()
    val rows = buildList {
        add(Triple("5", distribution.count5, palette.five.content))
        add(Triple("4", distribution.count4, palette.four.content))
        add(Triple("3", distribution.count3, palette.three.content))
        add(Triple("2", distribution.count2, palette.two.content))
        if (distribution.count1 > 0) add(Triple("1", distribution.count1, palette.one.content))
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.forEach { (label, count, color) ->
            val pct = if (distribution.total > 0) count * 100f / total else 0f
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge.tabular().copy(fontWeight = FontWeight.Bold),
                    color = color,
                    modifier = Modifier.width(14.dp),
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(10.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                ) {
                    if (count > 0) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth((count / total).coerceIn(0.03f, 1f))
                                .clip(CircleShape)
                                .background(color),
                        )
                    }
                }
                Text(
                    text = "$count (${pct.roundToInt()}%)",
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.width(68.dp),
                )
            }
        }
    }
}


@Composable
internal fun MetaRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall.tabular().copy(fontWeight = FontWeight.SemiBold))
    }
}


internal fun formatPercent(value: Double?): String =
    if (value == null) "—" else String.format(RU, "%.0f%%", value)

internal fun signed(value: Double): String {
    if (!value.isFinite() || abs(value) < 0.005) return "0,00"
    val prefix = if (value > 0.0) "+" else "−"
    return "$prefix${String.format(RU, "%.2f", abs(value))}"
}
