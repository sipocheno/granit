package ru.granit.diary.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.Duration
import java.time.LocalTime
import ru.granit.diary.R
import ru.granit.diary.core.model.calculator.ImportantWorkDetector
import ru.granit.diary.core.model.entity.Lesson
import ru.granit.diary.data.DateFormatting
import ru.granit.diary.ui.theme.tabular

/**
 * Карточка урока в ленте «Дневника».
 */
@Composable
fun LessonCard(
    lesson: Lesson,
    isCurrentLesson: Boolean,
    nowTime: LocalTime,
    onClick: () -> Unit,
    onToggleHomework: (homeworkId: String, completed: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    hasNote: Boolean = false,
    noteText: String? = null,
    changeBadge: String? = null,
) {
    val isCancelled = lesson.isCancelled
    val containerColor = when {
        isCancelled -> MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.55f)
        isCurrentLesson -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    val border = if (!isCancelled && isCurrentLesson) {
        BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f))
    } else {
        null
    }

    val progress = if (isCurrentLesson && !isCancelled && lesson.startTime != null && lesson.endTime != null) {
        val total = Duration.between(lesson.startTime, lesson.endTime).seconds.coerceAtLeast(1)
        val elapsed = Duration.between(lesson.startTime, nowTime).seconds.coerceIn(0, total)
        elapsed.toFloat() / total.toFloat()
    } else {
        0f
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = containerColor,
        border = border,
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
            ) {
                // Слева: номер и время (tnum)
                Column(
                    modifier = Modifier.width(58.dp),
                    horizontalAlignment = Alignment.Start,
                ) {
                    Text(
                        text = "${lesson.number} урок",
                        style = MaterialTheme.typography.labelMedium.tabular().copy(
                            fontWeight = if (isCurrentLesson) FontWeight.Bold else FontWeight.SemiBold,
                        ),
                        color = if (isCurrentLesson) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = DateFormatting.formatTime(lesson.startTime),
                        style = MaterialTheme.typography.bodySmall.tabular().copy(
                            fontWeight = FontWeight.Medium,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                    Text(
                        text = DateFormatting.formatTime(lesson.endTime),
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }

                Spacer(Modifier.width(10.dp))

                // Центр: предмет, кабинет, превью ДЗ (до 2 строк)
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = lesson.subjectName,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                textDecoration = if (isCancelled) TextDecoration.LineThrough else TextDecoration.None,
                            ),
                            color = if (isCancelled) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (isCancelled) {
                            Text(
                                text = stringResource(R.string.ui_otmenen),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = MaterialTheme.colorScheme.error,
                            )
                        } else if (isCurrentLesson) {
                            Text(
                                text = stringResource(R.string.diary_lesson_now),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        if (hasNote) {
                            androidx.compose.material3.Icon(
                                imageVector = Icons.Rounded.EditNote,
                                contentDescription = "Есть заметка",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }

                    val importantLabel = if (!isCancelled) ImportantWorkDetector.detectForLesson(lesson, noteText) else null
                    if (importantLabel != null || !changeBadge.isNullOrBlank()) {
                        Spacer(Modifier.height(3.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (!changeBadge.isNullOrBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                ) {
                                    Text(
                                        text = changeBadge,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            if (importantLabel != null) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.tertiaryContainer,
                                ) {
                                    Text(
                                        text = importantLabel,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                    }

                    lesson.room?.let { room ->
                        Text(
                            text = stringResource(R.string.diary_room, room),
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }

                    lesson.homework?.takeIf { it.isMeaningful }?.let { hw ->
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = hw.text,
                            style = MaterialTheme.typography.bodySmall.copy(
                                textDecoration = if (hw.isCompleted) TextDecoration.LineThrough else TextDecoration.None,
                            ),
                            color = if (hw.isCompleted) {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Spacer(Modifier.width(8.dp))

                // Справа: оценки + компактный чекбокс ДЗ
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (lesson.grades.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            lesson.grades.take(3).forEach { grade ->
                                GradeBadge(
                                    rawValue = grade.rawValue,
                                    numericValue = grade.value,
                                    size = 28.dp,
                                )
                            }
                        }
                    }
                    lesson.homework?.takeIf { it.isMeaningful }?.let { hw ->
                        Checkbox(
                            checked = hw.isCompleted,
                            onCheckedChange = { checked -> onToggleHomework(hw.id, checked) },
                            modifier = Modifier
                                .size(48.dp)
                                .layout { measurable, constraints ->
                                    val placeable = measurable.measure(constraints)
                                    val sizePx = 28.dp.roundToPx()
                                    layout(sizePx, sizePx) {
                                        placeable.place(
                                            (sizePx - placeable.width) / 2,
                                            (sizePx - placeable.height) / 2,
                                        )
                                    }
                                },
                            colors = CheckboxDefaults.colors(
                                checkedColor = MaterialTheme.colorScheme.primary,
                            ),
                        )
                    }
                }
            }

            if (isCurrentLesson && !isCancelled && lesson.startTime != null && lesson.endTime != null) {
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                )
            }
        }
    }
}
