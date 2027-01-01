package ru.granit.diary.feature.diary

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import ru.granit.diary.R
import ru.granit.diary.core.model.entity.Lesson
import ru.granit.diary.core.storage.db.entity.PersonalAttachmentEntity
import ru.granit.diary.data.AppClock
import ru.granit.diary.data.DateFormatting
import ru.granit.diary.ui.theme.tabular

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LessonNotePhotosRow(
    notePhotos: List<PersonalAttachmentEntity>,
    onAttachClick: () -> Unit,
    onOpenPhoto: (PersonalAttachmentEntity) -> Unit,
    onDeletePhoto: (PersonalAttachmentEntity) -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        AssistChip(
            onClick = onAttachClick,
            label = { Text(stringResource(R.string.ui_prikrepit_foto)) },
            leadingIcon = {
                Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
            },
        )
        notePhotos.forEach { photo ->
            AssistChip(
                onClick = { onOpenPhoto(photo) },
                label = { Text(photo.displayName, maxLines = 1) },
                trailingIcon = {
                    IconButton(
                        onClick = { onDeletePhoto(photo) },
                        modifier = Modifier.size(20.dp),
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Удалить фото", modifier = Modifier.size(14.dp))
                    }
                },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LessonReminderChips(
    lesson: Lesson,
    draftReminder: Long?,
    onSelectReminder: (Long?) -> Unit,
    onPickCustomTime: () -> Unit,
) {
    val today by AppClock.today.collectAsStateWithLifecycle()
    val zone = remember { ZoneId.systemDefault() }
    val today18 = remember(lesson.id, today) {
        LocalDateTime.of(today, LocalTime.of(18, 0)).atZone(zone).toInstant().toEpochMilli()
    }
    val tomorrow8 = remember(lesson.id, today) {
        LocalDateTime.of(today.plusDays(1), LocalTime.of(8, 0)).atZone(zone).toInstant().toEpochMilli()
    }
    val beforeLesson = remember(lesson.date, lesson.startTime) {
        val start = lesson.startTime ?: return@remember null
        LocalDateTime.of(lesson.date, start).minusMinutes(30).atZone(zone).toInstant().toEpochMilli()
    }
    val nowMillis = System.currentTimeMillis()
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        FilterChip(
            selected = draftReminder == null,
            onClick = { onSelectReminder(null) },
            label = { Text(stringResource(R.string.ui_bez_napominaniya)) },
        )
        if (today18 > nowMillis) {
            FilterChip(
                selected = draftReminder == today18,
                onClick = { onSelectReminder(today18) },
                label = { Text(stringResource(R.string.ui_segodnya_18_00)) },
            )
        }
        if (tomorrow8 > nowMillis) {
            FilterChip(
                selected = draftReminder == tomorrow8,
                onClick = { onSelectReminder(tomorrow8) },
                label = { Text(stringResource(R.string.ui_zavtra_08_00)) },
            )
        }
        if (beforeLesson != null && beforeLesson > nowMillis) {
            FilterChip(
                selected = draftReminder == beforeLesson,
                onClick = { onSelectReminder(beforeLesson) },
                label = { Text(stringResource(R.string.ui_za_30_min_do_uroka)) },
            )
        }
        FilterChip(
            selected = false,
            onClick = onPickCustomTime,
            label = { Text(stringResource(R.string.ui_svoe_vremya)) },
        )
    }
    draftReminder?.let { millis ->
        val dt = Instant.ofEpochMilli(millis).atZone(zone).toLocalDateTime()
        Text(
            text = "Напомнит: ${DateFormatting.weekdayAndDate(dt.toLocalDate())} в ${DateFormatting.formatTime(dt.toLocalTime())}",
            style = MaterialTheme.typography.labelSmall.tabular(),
            color = MaterialTheme.colorScheme.primary,
        )
    }
}
