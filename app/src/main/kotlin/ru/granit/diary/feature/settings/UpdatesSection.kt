package ru.granit.diary.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ru.granit.diary.R
import ru.granit.diary.data.AppUpdateInfo
import ru.granit.diary.data.DateFormatting
import ru.granit.diary.ui.theme.tabular

/**
 * Секция «Обновления» в настройках приложения.
 */
@Composable
internal fun UpdatesSection(
    currentVersionName: String,
    autoCheckEnabled: Boolean,
    isChecking: Boolean,
    availableUpdate: AppUpdateInfo?,
    downloadProgress: Int?,
    onSetAutoCheck: (Boolean) -> Unit,
    onCheckNow: () -> Unit,
    onCancelDownload: () -> Unit,
    onSkipUpdate: () -> Unit,
    onDownloadAndInstall: () -> Unit,
) {
    SettingsGroupCard(title = "Обновления") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.ui_tekuschaya_versiya), style = MaterialTheme.typography.bodyMedium)
            Text(
                text = "v$currentVersionName",
                style = MaterialTheme.typography.labelLarge.tabular().copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary,
            )
        }
        SwitchRow(
            title = "Проверять автоматически",
            subtitle = "Тихая проверка новых релизов на GitHub раз в 12 часов",
            checked = autoCheckEnabled,
            onCheckedChange = onSetAutoCheck,
        )
        ExportActionRow(
            label = "Проверить обновления",
            loading = isChecking,
            onClick = onCheckNow,
        )
        availableUpdate?.let { update ->
            val sizeText = DateFormatting.formatFileSize(update.apkSizeBytes)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = buildString {
                            append("Доступна версия v${update.versionName}")
                            if (sizeText != null) append(" · $sizeText")
                        },
                        style = MaterialTheme.typography.titleSmall.tabular().copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    if (!update.hasSha256) {
                        Text(
                            text = stringResource(R.string.ui_vnimanie_kontrolnaya_summa_sha_256_o),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    if (update.releaseNotes.isNotBlank()) {
                        Text(
                            text = update.releaseNotes,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                            maxLines = 6,
                        )
                    }
                    if (downloadProgress != null) {
                        LinearProgressIndicator(
                            progress = { downloadProgress / 100f },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Скачивание app-release.apk: $downloadProgress%",
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            TextButton(onClick = onCancelDownload) {
                                Text(stringResource(R.string.action_cancel))
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TextButton(onClick = onSkipUpdate, modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.ui_propustit))
                            }
                            TextButton(onClick = onDownloadAndInstall, modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.ui_skachat_i_ustanovit),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
