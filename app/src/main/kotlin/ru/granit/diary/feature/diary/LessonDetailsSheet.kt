package ru.granit.diary.feature.diary

import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.AssistChip
import androidx.compose.material3.IconButton
import androidx.compose.ui.platform.LocalContext
import ru.granit.diary.core.storage.db.entity.PersonalAttachmentEntity
import ru.granit.diary.data.LocalPhotoStore
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Room
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.SheetValue
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import ru.granit.diary.R
import ru.granit.diary.core.model.entity.Attachment
import ru.granit.diary.core.model.entity.Lesson
import ru.granit.diary.data.DateFormatting
import ru.granit.diary.ui.components.GradeBadge
import ru.granit.diary.ui.theme.tabular

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LessonDetailsSheet(
    lesson: Lesson,
    noteText: String,
    reminderAtEpochMillis: Long?,
    downloadingAttachmentId: String?,
    notePhotos: List<PersonalAttachmentEntity> = emptyList(),
    onAddNotePhoto: (localPath: String, displayName: String) -> Unit = { _, _ -> },
    onOpenNotePhoto: (PersonalAttachmentEntity) -> Unit = {},
    onDeleteNotePhoto: (PersonalAttachmentEntity) -> Unit = {},
    onSaveNote: (text: String, reminderAtEpochMillis: Long?) -> Unit,
    onDownloadAttachment: (Attachment) -> Unit,
    onDismiss: () -> Unit,
    onToggleHomework: (homeworkId: String, completed: Boolean) -> Unit,
    onOpenSubject: (subjectId: String, subjectName: String) -> Unit,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val sheetState = rememberBottomSheetState(
        SheetValue.Hidden,
        setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val uriHandler = LocalUriHandler.current
    var draftNote by remember(lesson.id, noteText) { mutableStateOf(noteText) }
    var draftReminder by remember(lesson.id, reminderAtEpochMillis) { mutableStateOf(reminderAtEpochMillis) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var pickedDateMillis by remember(lesson.id) { mutableStateOf<Long?>(null) }
    val speechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { res ->
        val spoken = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!spoken.isNullOrBlank()) {
            draftNote = if (draftNote.isBlank()) spoken else "${draftNote.trim()} $spoken"
        }
    }
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                val saved = LocalPhotoStore.copyFromUriAsync(context, uri)
                if (saved != null) {
                    onAddNotePhoto(saved.first, saved.second)
                } else {
                    Toast.makeText(context, "Не удалось сохранить фото", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Заголовок предмета
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = lesson.subjectName,
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = "${DateFormatting.formatTime(lesson.startTime)}–${DateFormatting.formatTime(lesson.endTime)}",
                            style = MaterialTheme.typography.bodySmall.tabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    lesson.room?.let { room ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(Icons.Rounded.Room, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = stringResource(R.string.diary_room, room),
                                style = MaterialTheme.typography.bodySmall.tabular(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                lesson.teacherName?.let { teacher ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Rounded.Person, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = teacher,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Тема урока
            lesson.topic?.let { topic ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = stringResource(R.string.diary_lesson_topic),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(text = topic, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            // Блок оценок
            if (lesson.grades.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.diary_grades_section),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    )
                    lesson.grades.forEach { grade ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                GradeBadge(
                                    rawValue = grade.rawValue,
                                    numericValue = grade.value,
                                    size = 38.dp,
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = grade.workType ?: "Оценка за урок",
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    )
                                    grade.comment?.let { comment ->
                                        Text(
                                            text = comment,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Блок ДЗ
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.diary_homework_section),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                )
                val hw = lesson.homework
                if (hw == null) {
                    Text(
                        text = stringResource(R.string.diary_no_homework),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            ru.granit.diary.ui.components.LinkableText(
                                text = hw.text,
                                linkColor = MaterialTheme.colorScheme.primary,
                            )

                            if (hw.attachments.isNotEmpty()) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                Text(
                                    text = stringResource(R.string.diary_attachments_section),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                hw.attachments.forEach { file ->
                                    val isDownloading = downloadingAttachmentId == file.id
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        onClick = { onDownloadAttachment(file) },
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            if (isDownloading) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(18.dp),
                                                    strokeWidth = 2.dp,
                                                )
                                            } else {
                                                Icon(
                                                    imageVector = Icons.Rounded.AttachFile,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp),
                                                    tint = MaterialTheme.colorScheme.primary,
                                                )
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = file.title,
                                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                                )
                                                DateFormatting.formatFileSize(file.sizeBytes)?.let { sizeLabel ->
                                                    Text(
                                                        text = sizeLabel,
                                                        style = MaterialTheme.typography.labelSmall.tabular(),
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = stringResource(R.string.action_done),
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                )
                                Switch(
                                    checked = hw.isCompleted,
                                    onCheckedChange = { onToggleHomework(hw.id, it) },
                                )
                            }
                        }
                    }
                }
            }

            // Личная заметка к уроку
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        Icons.Rounded.EditNote,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = stringResource(R.string.ui_lichnaya_zametka),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    )
                }
                OutlinedTextField(
                    value = draftNote,
                    onValueChange = { draftNote = it },
                    placeholder = { Text(stringResource(R.string.ui_naprimer_prinesti_formu_tsirkul_ili)) },
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
                                    putExtra(RecognizerIntent.EXTRA_PROMPT, "Надиктуйте заметку к уроку")
                                }
                                try {
                                    speechLauncher.launch(intent)
                                } catch (_: Exception) {
                                    Toast.makeText(context, "Голосовой ввод недоступен", Toast.LENGTH_SHORT).show()
                                }
                            },
                        ) {
                            Icon(Icons.Rounded.Mic, contentDescription = "Голосовой ввод")
                        }
                    },
                    minLines = 2,
                    maxLines = 4,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AssistChip(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        },
                        label = { Text(stringResource(R.string.ui_prikrepit_foto)) },
                        leadingIcon = {
                            Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                    )
                    notePhotos.forEach { photo ->
                        AssistChip(
                            onClick = { onOpenNotePhoto(photo) },
                            label = { Text(photo.displayName, maxLines = 1) },
                            trailingIcon = {
                                IconButton(
                                    onClick = { onDeleteNotePhoto(photo) },
                                    modifier = Modifier.size(20.dp),
                                ) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Удалить фото", modifier = Modifier.size(14.dp))
                                }
                            },
                        )
                    }
                }
                val zone = remember { ZoneId.systemDefault() }
                val today18 = remember(lesson.id) {
                    LocalDateTime.of(java.time.LocalDate.now(), LocalTime.of(18, 0))
                        .atZone(zone).toInstant().toEpochMilli()
                }
                val tomorrow8 = remember(lesson.id) {
                    LocalDateTime.of(java.time.LocalDate.now().plusDays(1), LocalTime.of(8, 0))
                        .atZone(zone).toInstant().toEpochMilli()
                }
                val beforeLesson = remember(lesson.id) {
                    LocalDateTime.of(lesson.date, lesson.startTime).minusMinutes(30)
                        .atZone(zone).toInstant().toEpochMilli()
                }
                val nowMillis = System.currentTimeMillis()
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(
                        selected = draftReminder == null,
                        onClick = { draftReminder = null },
                        label = { Text(stringResource(R.string.ui_bez_napominaniya)) },
                    )
                    if (today18 > nowMillis) {
                        FilterChip(
                            selected = draftReminder == today18,
                            onClick = { draftReminder = today18 },
                            label = { Text(stringResource(R.string.ui_segodnya_18_00)) },
                        )
                    }
                    if (tomorrow8 > nowMillis) {
                        FilterChip(
                            selected = draftReminder == tomorrow8,
                            onClick = { draftReminder = tomorrow8 },
                            label = { Text(stringResource(R.string.ui_zavtra_08_00)) },
                        )
                    }
                    if (beforeLesson > nowMillis) {
                        FilterChip(
                            selected = draftReminder == beforeLesson,
                            onClick = { draftReminder = beforeLesson },
                            label = { Text(stringResource(R.string.ui_za_30_min_do_uroka)) },
                        )
                    }
                    FilterChip(
                        selected = false,
                        onClick = { showDatePicker = true },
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
                if (draftNote.trim() != noteText.trim() || draftReminder != reminderAtEpochMillis) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(onClick = { onSaveNote(draftNote, draftReminder) }) {
                            Text(stringResource(R.string.action_save))
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        val startMillis = java.time.LocalDateTime.of(lesson.date, lesson.startTime)
                            .atZone(ZoneId.systemDefault())
                            .toInstant()
                            .toEpochMilli()
                        val endMillis = java.time.LocalDateTime.of(lesson.date, lesson.endTime)
                            .atZone(ZoneId.systemDefault())
                            .toInstant()
                            .toEpochMilli()
                        val calIntent = android.content.Intent(android.content.Intent.ACTION_INSERT).apply {
                            data = android.provider.CalendarContract.Events.CONTENT_URI
                            putExtra(android.provider.CalendarContract.Events.TITLE, lesson.subjectName)
                            putExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMillis)
                            putExtra(android.provider.CalendarContract.EXTRA_EVENT_END_TIME, endMillis)
                            lesson.room?.let {
                                putExtra(android.provider.CalendarContract.Events.EVENT_LOCATION, "Каб. $it")
                            }
                            val desc = buildList {
                                lesson.topic?.let { add("Тема: $it") }
                                lesson.homework?.takeIf { it.isMeaningful }?.let { add("ДЗ: ${it.text}") }
                            }.joinToString("\n")
                            if (desc.isNotBlank()) {
                                putExtra(android.provider.CalendarContract.Events.DESCRIPTION, desc)
                            }
                        }
                        try {
                            context.startActivity(calIntent)
                        } catch (_: Exception) {
                            Toast.makeText(context, "Не найдено приложение календаря", Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text(stringResource(R.string.ui_v_kalendar), maxLines = 1)
                }
                Button(
                    onClick = {
                        onDismiss()
                        onOpenSubject(lesson.subjectId, lesson.subjectName)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Icon(Icons.Rounded.BarChart, contentDescription = null, modifier = Modifier.size(18.dp))
                    Box(Modifier.size(8.dp))
                    Text(stringResource(R.string.diary_open_subject_grades), maxLines = 1)
                }
            }
        }
    }

    if (showDatePicker) {
        val localDateForPicker = draftReminder?.let {
            Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate()
        } ?: java.time.LocalDate.now()
        val initialUtcMillis = localDateForPicker
            .atStartOfDay(ZoneId.of("UTC"))
            .toInstant()
            .toEpochMilli()
        val dateState = rememberDatePickerState(
            initialSelectedDateMillis = initialUtcMillis,
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickedDateMillis = dateState.selectedDateMillis
                        showDatePicker = false
                        if (pickedDateMillis != null) {
                            showTimePicker = true
                        }
                    },
                ) { Text(stringResource(R.string.ui_dalee)) }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        ) {
            DatePicker(state = dateState)
        }
    }

    if (showTimePicker) {
        val timeState = rememberTimePickerState(initialHour = 18, initialMinute = 0, is24Hour = true)
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text(stringResource(R.string.ui_vremya_napominaniya)) },
            text = { TimePicker(state = timeState) },
            confirmButton = {
                TextButton(
                    onClick = {
                        val zone = ZoneId.systemDefault()
                        val selectedDate = Instant.ofEpochMilli(pickedDateMillis ?: System.currentTimeMillis())
                            .atZone(ZoneId.of("UTC"))
                            .toLocalDate()
                        draftReminder = LocalDateTime.of(
                            selectedDate,
                            LocalTime.of(timeState.hour, timeState.minute),
                        ).atZone(zone).toInstant().toEpochMilli()
                        showTimePicker = false
                    },
                ) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}
