package ru.granit.diary.ui.components

import android.app.WallpaperManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ru.granit.diary.R
import ru.granit.diary.data.ExportedFile

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExportActionDialog(
    exported: ExportedFile,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onSetWallpaper: ((flags: Int) -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val destinationHint = if (exported.isImage) {
        "Сохранится в Pictures/Гранит"
    } else {
        "Сохранится в Downloads/Гранит"
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(exported.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = exported.fileName,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                )
                Text(
                    text = destinationHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (exported.isImage && onSetWallpaper != null) {
                    Text(
                        text = stringResource(R.string.ui_ustanovit_kak_oboi),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        AssistChip(
                            onClick = { onSetWallpaper(WallpaperManager.FLAG_LOCK) },
                            label = { Text(stringResource(R.string.ui_blokirovka)) },
                        )
                        AssistChip(
                            onClick = { onSetWallpaper(WallpaperManager.FLAG_SYSTEM) },
                            label = { Text(stringResource(R.string.ui_rabochiy_stol)) },
                        )
                        AssistChip(
                            onClick = {
                                onSetWallpaper(WallpaperManager.FLAG_LOCK or WallpaperManager.FLAG_SYSTEM)
                            },
                            label = { Text(stringResource(R.string.ui_oba_ekrana)) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onSave) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_cancel))
                }
                TextButton(onClick = onShare) {
                    Text(stringResource(R.string.ui_podelitsya))
                }
            }
        },
    )
}
