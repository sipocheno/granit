package ru.granit.diary.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ru.granit.diary.core.model.entity.Period
import ru.granit.diary.data.DateFormatting
import ru.granit.diary.ui.theme.tabular

/**
 * Общая строка выбора учебного периода с отображением дат выбранного диапазона.
 */
@Composable
fun PeriodChipsRow(
    periods: List<Period>,
    selectedPeriodId: String?,
    onSelect: (Period) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (periods.isEmpty()) return
    val active = periods.firstOrNull { it.id == selectedPeriodId }
    Column(modifier = modifier) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(periods, key = { it.id }) { period ->
                FilterChip(
                    selected = period.id == selectedPeriodId,
                    onClick = { onSelect(period) },
                    label = { Text(period.title, maxLines = 1) },
                )
            }
        }
        active?.let { period ->
            Text(
                text = "${DateFormatting.dayMonthShort(period.startDate)} — ${DateFormatting.dayMonthShort(period.endDate)}",
                style = MaterialTheme.typography.labelSmall.tabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
            )
        }
    }
}
