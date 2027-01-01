package ru.granit.diary.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import ru.granit.diary.data.DateFormatting
import ru.granit.diary.ui.theme.LocalGradePalette
import ru.granit.diary.ui.theme.tabular

/**
 * Общая горизонтальная полоса дней с индикаторами (оценки / невыполненные ДЗ).
 */
@Composable
fun HorizontalDayStrip(
    dates: List<LocalDate>,
    selectedDate: LocalDate?,
    today: LocalDate,
    onSelectDate: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    primaryDotDates: Set<LocalDate> = emptySet(),
    secondaryDotDates: Set<LocalDate> = emptySet(),
    autoScrollToTarget: LocalDate? = null,
) {
    val listState = rememberLazyListState()
    val palette = LocalGradePalette.current

    LaunchedEffect(dates, autoScrollToTarget) {
        val target = autoScrollToTarget ?: return@LaunchedEffect
        val idx = dates.indexOf(target)
        if (idx >= 0) {
            listState.animateScrollToItem((idx - 2).coerceAtLeast(0))
        }
    }

    LazyRow(
        state = listState,
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(dates, key = { it.toEpochDay() }) { date ->
            val isSelected = date == selectedDate
            val isToday = date == today
            val hasPrimary = date in primaryDotDates
            val hasSecondary = date in secondaryDotDates
            val bg = when {
                isSelected -> MaterialTheme.colorScheme.primary
                isToday -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                else -> MaterialTheme.colorScheme.surfaceContainerLow
            }
            val fg = when {
                isSelected -> MaterialTheme.colorScheme.onPrimary
                isToday -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.onSurface
            }
            Column(
                modifier = Modifier
                    .width(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(bg)
                    .semantics {
                        selected = isSelected
                        contentDescription = buildString {
                            append(DateFormatting.weekdayAndDate(date))
                            if (hasPrimary) append(", есть оценки")
                            if (hasSecondary) append(", есть домашнее задание")
                        }
                    }
                    .clickable { onSelectDate(date) }
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = DateFormatting.shortWeekday(date),
                    style = MaterialTheme.typography.labelSmall,
                    color = fg.copy(alpha = if (isSelected) 0.9f else 0.72f),
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = date.dayOfMonth.toString(),
                    style = MaterialTheme.typography.titleSmall.tabular().copy(fontWeight = FontWeight.Bold),
                    color = fg,
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.height(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (hasPrimary) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isSelected) MaterialTheme.colorScheme.onPrimary
                                    else palette.five.content,
                                ),
                        )
                    }
                    if (hasSecondary) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isSelected) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                                    else MaterialTheme.colorScheme.tertiary,
                                ),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Равномерная полоса дней недели (5/6/7 дней) на базе тех же цветов и индикаторов, что и [HorizontalDayStrip].
 */
@Composable
fun EqualWidthWeekStrip(
    dates: List<LocalDate>,
    selectedDate: LocalDate,
    today: LocalDate,
    onSelectDate: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    primaryDotDates: Set<LocalDate> = emptySet(),
    secondaryDotDates: Set<LocalDate> = emptySet(),
) {
    val palette = LocalGradePalette.current
    Row(
        modifier = modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        dates.forEach { date ->
            val isSelected = date == selectedDate
            val isToday = date == today
            val hasPrimary = date in primaryDotDates
            val hasSecondary = date in secondaryDotDates
            val bg = when {
                isSelected -> MaterialTheme.colorScheme.primary
                isToday -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                else -> MaterialTheme.colorScheme.surfaceContainerLow
            }
            val fg = when {
                isSelected -> MaterialTheme.colorScheme.onPrimary
                isToday -> MaterialTheme.colorScheme.onPrimaryContainer
                else -> MaterialTheme.colorScheme.onSurface
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(bg)
                    .semantics {
                        selected = isSelected
                        contentDescription = buildString {
                            append(DateFormatting.weekdayAndDate(date))
                            if (hasPrimary) append(", есть оценки")
                            if (hasSecondary) append(", есть домашнее задание")
                        }
                    }
                    .clickable { onSelectDate(date) }
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = DateFormatting.shortWeekday(date),
                    style = MaterialTheme.typography.labelSmall,
                    color = fg.copy(alpha = if (isSelected) 0.85f else 0.7f),
                )
                Text(
                    text = date.dayOfMonth.toString(),
                    style = MaterialTheme.typography.titleSmall.tabular().copy(
                        fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Medium,
                    ),
                    color = fg,
                )
                Row(
                    modifier = Modifier.height(5.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (hasPrimary) {
                        Box(
                            modifier = Modifier
                                .size(4.5.dp)
                                .clip(CircleShape)
                                .background(if (isSelected) fg else palette.five.content),
                        )
                    }
                    if (hasSecondary) {
                        Box(
                            modifier = Modifier
                                .size(4.5.dp)
                                .clip(CircleShape)
                                .background(if (isSelected) fg.copy(alpha = 0.75f) else palette.three.content),
                        )
                    }
                }
            }
        }
    }
}
