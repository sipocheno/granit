package ru.granit.diary.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import ru.granit.diary.R
import ru.granit.diary.data.DateFormatting
import ru.granit.diary.ui.theme.tabular

@Composable
internal fun BackupAndExportSection(
    exportingKey: String?,
    backupZipProgress: Int?,
    photoStorageCount: Int,
    photoStorageBytes: Long,
    onExportGradesPdf: () -> Unit,
    onExportGradeCard: (darkTheme: Boolean) -> Unit,
    onOpenWallpaperDialog: () -> Unit,
    onExportScheduleIcs: () -> Unit,
    onExportSchedulePdf: () -> Unit,
    onExportNotesMarkdown: () -> Unit,
    onImportNotesMarkdown: () -> Unit,
    onExportSchoolConfig: () -> Unit,
    onImportSchoolConfig: () -> Unit,
    onShowSchoolConfigQr: () -> Unit,
    onExportBackupJson: () -> Unit,
    onImportBackupJson: () -> Unit,
    onExportBackupZip: () -> Unit,
    onImportBackupZip: () -> Unit,
    onCleanupOrphanedPhotos: () -> Unit,
) {
    SettingsGroupCard(title = stringResource(R.string.settings_section_export)) {
        ExportActionRow(
            label = stringResource(R.string.settings_export_pdf),
            loading = exportingKey == "pdf",
            onClick = onExportGradesPdf,
        )
        ExportActionRow(
            label = "Карточка оценок (тёмная тема)",
            loading = exportingKey == "card_dark",
            onClick = { onExportGradeCard(true) },
        )
        ExportActionRow(
            label = "Карточка оценок (светлая тема)",
            loading = exportingKey == "card_light",
            onClick = { onExportGradeCard(false) },
        )
        ExportActionRow(
            label = "Конструктор обоев расписания…",
            loading = exportingKey == "wp_v" || exportingKey == "wp_h",
            onClick = onOpenWallpaperDialog,
        )
        ExportActionRow(
            label = stringResource(R.string.settings_export_ics),
            loading = exportingKey == "ics",
            onClick = onExportScheduleIcs,
        )
        ExportActionRow(
            label = "Расписание недели (PDF для печати)",
            loading = exportingKey == "sched_pdf",
            onClick = onExportSchedulePdf,
        )
        ExportActionRow(
            label = "Заметки к урокам (Markdown)",
            loading = exportingKey == "md",
            onClick = onExportNotesMarkdown,
        )
        TextButton(
            onClick = onImportNotesMarkdown,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.ui_importirovat_zametki_markdown), modifier = Modifier.fillMaxWidth())
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        ExportActionRow(
            label = "Поделиться конфигом звонков и весов",
            loading = exportingKey == "school_config",
            onClick = onExportSchoolConfig,
        )
        TextButton(
            onClick = onImportSchoolConfig,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.ui_importirovat_konfig_zvonkov_i_vesov), modifier = Modifier.fillMaxWidth())
        }
        TextButton(
            onClick = onShowSchoolConfigQr,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("QR-код конфига звонков и весов", modifier = Modifier.fillMaxWidth())
        }
        Text(
            text = stringResource(R.string.settings_backup_scope),
            style = MaterialTheme.typography.bodySmall.tabular(),
        )
        ExportActionRow(
            label = stringResource(R.string.settings_export_backup),
            loading = exportingKey == "backup_json",
            onClick = onExportBackupJson,
        )
        TextButton(
            onClick = onImportBackupJson,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.settings_import_backup), modifier = Modifier.fillMaxWidth())
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        ExportActionRow(
            label = "Экспорт бэкапа с фото (ZIP)",
            loading = exportingKey == "zip",
            onClick = onExportBackupZip,
        )
        TextButton(
            onClick = onImportBackupZip,
            enabled = exportingKey != "zip_import",
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.ui_import_bekapa_s_foto_zip), modifier = Modifier.fillMaxWidth())
        }
        backupZipProgress?.let { zipPct ->
            LinearProgressIndicator(
                progress = { zipPct / 100f },
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = if (exportingKey == "zip_import") {
                    "Распаковка архива: $zipPct%"
                } else {
                    "Упаковка архива: $zipPct%"
                },
                style = MaterialTheme.typography.labelSmall.tabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val photoSize = DateFormatting.formatFileSize(photoStorageBytes) ?: "0 Б"
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Локальные фото: $photoStorageCount шт. · $photoSize",
                style = MaterialTheme.typography.bodySmall.tabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (photoStorageCount > 0) {
                TextButton(onClick = onCleanupOrphanedPhotos) {
                    Text(stringResource(R.string.ui_ochistit_lishnie))
                }
            }
        }
    }
}
