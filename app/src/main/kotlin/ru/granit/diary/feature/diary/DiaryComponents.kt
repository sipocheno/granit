package ru.granit.diary.feature.diary

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.Duration
import java.time.LocalTime
import ru.granit.diary.core.model.entity.Lesson
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import java.time.LocalDate
import ru.granit.diary.data.DateFormatting
import ru.granit.diary.ui.theme.tabular

/**
 * Компактная плашка пользовательской заметки/тега на выбранный день.
 */
@Composable
internal fun DayNoteBanner(
    noteText: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (noteText.isNotBlank()) {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.EditNote,
                contentDescription = null,
                tint = if (noteText.isNotBlank()) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = noteText.ifBlank { "Добавить заметку или тег на день…" },
                style = MaterialTheme.typography.bodySmall.copy(
                    fontWeight = if (noteText.isNotBlank()) FontWeight.Medium else FontWeight.Normal,
                ),
                color = if (noteText.isNotBlank()) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DayNoteDialog(
    date: LocalDate,
    initialText: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember(date, initialText) { mutableStateOf(initialText) }
    val quickTags = listOf(
        "Поход в музей",
        "Сокращённые уроки",
        "Олимпиада",
        "Контрольный день",
        "Экскурсия",
        "Собрание",
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Заметка на ${DateFormatting.weekdayAndDate(date)}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = { Text("Например: Сокращённые уроки — день учителя") },
                    minLines = 2,
                    maxLines = 4,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    quickTags.forEach { tag ->
                        FilterChip(
                            selected = text.contains(tag, ignoreCase = true),
                            onClick = {
                                val parts = text.split("·").map { it.trim() }.filter { it.isNotEmpty() }
                                text = if (parts.any { it.equals(tag, ignoreCase = true) }) {
                                    parts.filterNot { it.equals(tag, ignoreCase = true) }.joinToString(" · ")
                                } else if (text.isBlank()) {
                                    tag
                                } else {
                                    "${text.trim()} · $tag"
                                }
                            },
                            label = { Text(tag, style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(text) }) {
                Text("Сохранить")
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    if (initialText.isNotBlank()) onSave("") else onDismiss()
                },
            ) {
                Text(if (initialText.isNotBlank()) "Удалить" else "Отмена")
            }
        },
    )
}

@Composable
internal fun LessonCountdownBanner(
    lesson: Lesson,
    nowTime: LocalTime,
    isOngoing: Boolean,
    onClick: () -> Unit,
) {
    if (lesson.startTime == null || (isOngoing && lesson.endTime == null)) return
    val (title, badgeText, progress) = if (isOngoing) {
        val totalSec = Duration.between(lesson.startTime, lesson.endTime).seconds.coerceAtLeast(1L)
        val elapsedSec = Duration.between(lesson.startTime, nowTime).seconds.coerceIn(0L, totalSec)
        val leftMin = ((totalSec - elapsedSec + 59) / 60).toInt().coerceAtLeast(1)
        Triple(
            "Идёт: ${lesson.subjectName}",
            "ещё $leftMin мин",
            (elapsedSec.toFloat() / totalSec.toFloat()).coerceIn(0f, 1f),
        )
    } else {
        val leftMin = Duration.between(nowTime, lesson.startTime).toMinutes().toInt().coerceAtLeast(1)
        Triple(
            "Далее: ${lesson.subjectName}",
            "через $leftMin мин",
            0f,
        )
    }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.size(8.dp))
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelMedium.tabular().copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                )
            }
            if (isOngoing) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.14f),
                )
            }
        }
    }
}
