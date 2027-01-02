package ru.granit.diary.feature.grades

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.granit.diary.core.model.calculator.CertificateStatus
import ru.granit.diary.core.model.calculator.HonorCertificateResult
import ru.granit.diary.data.ArchiveFinalsExporter
import ru.granit.diary.data.ExportManager
import ru.granit.diary.ui.components.GradeBadge
import ru.granit.diary.ui.theme.LocalGradePalette
import ru.granit.diary.ui.theme.tabular

@Composable
internal fun HonorCertificateCard(
    result: HonorCertificateResult,
    yearLabel: String? = null,
    rows: List<ArchiveSubjectFinalRow> = emptyList(),
) {
    if (result.status == CertificateStatus.NO_DATA) return
    val context = LocalContext.current
    val palette = LocalGradePalette.current
    val scope = rememberCoroutineScope()
    val isDarkTheme = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    var isExporting by remember { mutableStateOf(false) }
    val (title, pair) = when (result.status) {
        CertificateStatus.RED_EXCELLENT -> "Аттестат с отличием" to palette.five
        CertificateStatus.SILVER_CHANCE -> "Шанс на серебряную медаль" to palette.four
        CertificateStatus.GOOD -> "Без троек (${result.fours} четв.)" to palette.four
        CertificateStatus.NEEDS_WORK -> "Есть оценки ≤ 3" to palette.three
        CertificateStatus.NO_DATA -> return
    }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = pair.container.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = pair.content,
                    )
                    Text(
                        text = buildString {
                            append("5:${result.fives}  4:${result.fours}")
                            if (result.threes > 0) append("  3:${result.threes}")
                            if (result.twos > 0) append("  2:${result.twos}")
                            if (result.ones > 0) append("  1:${result.ones}")
                        },
                        style = MaterialTheme.typography.labelSmall.tabular().copy(fontWeight = FontWeight.SemiBold),
                        color = pair.content,
                    )
                }
                if (rows.isNotEmpty() && yearLabel != null) {
                    IconButton(
                        enabled = !isExporting,
                        onClick = {
                            if (isExporting) return@IconButton
                            isExporting = true
                            val cardTitle = "Итоги $yearLabel"
                            val cardRows = rows.map { it.subjectName to it.finals }
                            scope.launch {
                                try {
                                    val exported = withContext(Dispatchers.IO) {
                                        ArchiveFinalsExporter.exportPngCard(
                                            context = context,
                                            title = cardTitle,
                                            rows = cardRows,
                                            darkTheme = isDarkTheme,
                                        )
                                    }
                                    ExportManager.shareUri(context, exported.uri, exported.mimeType, exported.title)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    // Не роняем UI при сбое генерации или сохранения карточки.
                                } finally {
                                    isExporting = false
                                }
                            }
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = "Экспортировать карточку итогов",
                            tint = pair.content,
                        )
                    }
                }
            }
            if (result.subjectsToImprove.isNotEmpty()) {
                val listText = result.subjectsToImprove.take(4).joinToString(", ") +
                    if (result.subjectsToImprove.size > 4) " и ещё ${result.subjectsToImprove.size - 4}" else ""
                Text(
                    text = "До «5»: $listText",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AllYearsMatrixSheet(
    years: List<Int>,
    rows: List<AllYearsMatrixRow>,
    onDismiss: () -> Unit,
) {
    val sortedYears = years.sorted()
    val scrollState = rememberScrollState()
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
                .padding(horizontal = 16.dp)
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Аттестат · Динамика по годам",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            )
            if (rows.isEmpty() || sortedYears.isEmpty()) {
                Text(
                    text = "Итоговые оценки за прошлые годы пока не загружены",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(scrollState)
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Предмет",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        modifier = Modifier.width(150.dp),
                    )
                    sortedYears.forEach { ys ->
                        Text(
                            text = "${ys % 100}/${(ys + 1) % 100}",
                            style = MaterialTheme.typography.labelSmall.tabular().copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.width(40.dp),
                        )
                    }
                }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(rows, key = { it.key }, contentType = { "matrix_row" }) { row ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(scrollState),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = row.subjectName,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                maxLines = 1,
                                modifier = Modifier.width(150.dp),
                            )
                            sortedYears.forEach { ys ->
                                val fg = row.gradesByYear[ys]
                                Box(
                                    modifier = Modifier.width(40.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (fg != null) {
                                        GradeBadge(
                                            rawValue = fg.rawValue,
                                            numericValue = fg.value,
                                            size = 30.dp,
                                        )
                                    } else {
                                        Text(
                                            text = "—",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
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

@Composable
internal fun ArchiveFinalRowCard(row: ArchiveSubjectFinalRow) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = row.subjectName,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
                maxLines = 2,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                row.finals.forEach { fg ->
                    val shortLabel = when (fg.estimateTypeCode) {
                        "3011" -> if (row.finals.size > 1) "Год" else null
                        "3012" -> "Экз"
                        "5544" -> "Квал"
                        "3013" -> "Итог"
                        else -> fg.estimateTypeName?.take(4)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        if (shortLabel != null) {
                            Text(
                                text = shortLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                        GradeBadge(
                            rawValue = fg.rawValue,
                            numericValue = fg.value,
                            size = 34.dp,
                        )
                    }
                }
            }
        }
    }
}
