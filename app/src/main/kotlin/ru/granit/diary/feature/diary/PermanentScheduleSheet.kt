package ru.granit.diary.feature.diary

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import java.time.DayOfWeek
import java.time.LocalDate
import ru.granit.diary.core.model.entity.Lesson
import ru.granit.diary.data.DateFormatting
import ru.granit.diary.ui.components.EmptyStateCard
import ru.granit.diary.ui.theme.tabular
import androidx.compose.ui.res.stringResource
import ru.granit.diary.R

/**
 * Офлайн-справочник расписания по дням недели (сетка Пн–Сб с пометками отмен и замен).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PermanentScheduleSheet(
    weekLessonsByDate: Map<LocalDate, List<Lesson>>,
    changedLessonKeys: Set<Pair<Long, Int>>,
    onSelectDate: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        SheetValue.Hidden,
        setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val sortedDays = weekLessonsByDate.entries
        .filter { it.key.dayOfWeek != DayOfWeek.SUNDAY || it.value.isNotEmpty() }
        .sortedBy { it.key }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.ui_setka_nedeli_pn_sb),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            )
            if (sortedDays.all { it.value.isEmpty() }) {
                EmptyStateCard(title = "В кэше нет уроков за текущую неделю")
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 480.dp),
                ) {
                    items(sortedDays, key = { it.key.toEpochDay() }, contentType = { "week_day_ref" }) { (date, lessons) ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { onSelectDate(date) },
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = DateFormatting.weekdayAndDate(date),
                                    style = MaterialTheme.typography.titleSmall.tabular().copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                if (lessons.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.ui_urokov_net),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                } else {
                                    lessons.sortedBy { it.number }.forEachIndexed { idx, lesson ->
                                        val isChanged = (date.toEpochDay() to lesson.number) in changedLessonKeys
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Text(
                                                text = "${lesson.number}.",
                                                style = MaterialTheme.typography.labelMedium.tabular(),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            Text(
                                                text = lesson.subjectName,
                                                style = MaterialTheme.typography.bodyMedium.copy(
                                                    textDecoration = if (lesson.isCancelled) TextDecoration.LineThrough else TextDecoration.None,
                                                    fontWeight = if (isChanged) FontWeight.SemiBold else FontWeight.Normal,
                                                ),
                                                color = if (lesson.isCancelled) {
                                                    MaterialTheme.colorScheme.error
                                                } else {
                                                    MaterialTheme.colorScheme.onSurface
                                                },
                                                modifier = Modifier.weight(1f),
                                            )
                                            if (lesson.isCancelled) {
                                                Text(
                                                    text = stringResource(R.string.ui_otm),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.error,
                                                )
                                            } else if (isChanged) {
                                                Text(
                                                    text = stringResource(R.string.ui_zamena),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.tertiary,
                                                )
                                            } else if (!lesson.room.isNullOrBlank()) {
                                                Text(
                                                    text = lesson.room.orEmpty(),
                                                    style = MaterialTheme.typography.labelSmall.tabular(),
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                        if (idx < lessons.lastIndex) {
                                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
