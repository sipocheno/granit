package ru.granit.diary.feature.homework

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import ru.granit.diary.core.model.entity.Homework
import ru.granit.diary.data.DateFormatting
import ru.granit.diary.ui.components.EmptyStateCard

/**
 * Красивая шторка быстрого шаринга списка ДЗ (Telegram / WhatsApp) с выбором предметов и предпросмотром.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun ShareHomeworkSheet(
    groupedByDate: Map<LocalDate, List<Homework>>,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))
    val allItems = remember(groupedByDate) { groupedByDate.values.flatten() }
    val allSubjects = remember(allItems) { allItems.map { it.subjectName }.distinct().sorted() }
    var selectedSubjects by remember(allSubjects) { mutableStateOf(allSubjects.toSet()) }
    var onlyUndone by remember { mutableStateOf(true) }

    val formattedText = remember(groupedByDate, selectedSubjects, onlyUndone) {
        buildString {
            appendLine("📚 Домашние задания")
            groupedByDate.forEach { (date, list) ->
                val filtered = list.filter {
                    it.subjectName in selectedSubjects && (!onlyUndone || !it.isCompleted)
                }
                if (filtered.isNotEmpty()) {
                    appendLine()
                    appendLine("▸ ${DateFormatting.homeworkSectionHeader(date)}")
                    filtered.forEach { hw ->
                        val prefix = when {
                            hw.isCompleted -> "✅"
                            hw.isHighPriority -> "🔥"
                            hw.isInProgress -> "⏳"
                            else -> "•"
                        }
                        appendLine("$prefix ${hw.subjectName}: ${hw.text}")
                    }
                }
            }
        }.trim()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Поделиться списком ДЗ",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            )
            FilterChip(
                selected = onlyUndone,
                onClick = { onlyUndone = !onlyUndone },
                label = { Text("Только невыполненные") },
            )
            if (allSubjects.size > 1) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    allSubjects.forEach { subj ->
                        val isSelected = subj in selectedSubjects
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                selectedSubjects = if (isSelected) selectedSubjects - subj else selectedSubjects + subj
                            },
                            label = { Text(subj, maxLines = 1) },
                        )
                    }
                }
            }
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = formattedText,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(12.dp),
                    maxLines = 10,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cb.setPrimaryClip(ClipData.newPlainText("Домашние задания", formattedText))
                        Toast.makeText(context, "Список ДЗ скопирован", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("Скопировать")
                }
                Button(
                    onClick = {
                        val share = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, formattedText)
                        }
                        try {
                            context.startActivity(Intent.createChooser(share, "Отправить ДЗ"))
                        } catch (_: Exception) {
                        }
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("Отправить")
                }
            }
        }
    }
}

/**
 * Архив выполненных личных заданий с восстановлением и копированием на завтра.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PersonalHomeworkArchiveSheet(
    items: List<Homework>,
    onRestore: (Homework) -> Unit,
    onCopyToTomorrow: (Homework) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Архив личных ДЗ",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            )
            if (items.isEmpty()) {
                EmptyStateCard(
                    title = "Архив пока пуст",
                    subtitle = "Здесь появятся выполненные личные задания",
                )
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(items, key = { it.id }, contentType = { "archive_personal_hw" }) { hw ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = hw.subjectName,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    )
                                    Text(
                                        text = DateFormatting.dayMonthShort(hw.date),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Text(
                                    text = hw.text,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End,
                                ) {
                                    TextButton(onClick = { onCopyToTomorrow(hw) }) {
                                        Text("На завтра")
                                    }
                                    TextButton(onClick = { onRestore(hw) }) {
                                        Text("Восстановить")
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}
