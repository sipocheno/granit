package ru.granit.diary.feature.diary

import android.content.Context
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.edit
import ru.granit.diary.BuildConfig
import ru.granit.diary.R

/**
 * Одноразовое окно «Что нового» после обновления версии приложения.
 */
@Composable
internal fun WhatsNewDialogIfUpgraded() {
    val context = LocalContext.current
    val currentVersion = BuildConfig.VERSION_NAME
    var visible by remember {
        val sp = context.getSharedPreferences("granit_whats_new", Context.MODE_PRIVATE)
        val lastSeen = sp.getString("last_seen_version", null)
        if (lastSeen == null) {
            sp.edit { putString("last_seen_version", currentVersion) }
            mutableStateOf(false)
        } else {
            mutableStateOf(lastSeen != currentVersion)
        }
    }
    if (!visible) return
    val markSeen = {
        context.getSharedPreferences("granit_whats_new", Context.MODE_PRIVATE)
            .edit { putString("last_seen_version", currentVersion) }
        visible = false
    }
    AlertDialog(
        onDismissRequest = markSeen,
        title = { Text("Что нового в v$currentVersion") },
        text = {
            Text(
                text = buildString {
                    appendLine("• Онбординг при первом запуске и WCAG AA палитры с формами для дальтоников")
                    appendLine("• QR-обмен конфигом звонков и весов, архивные учебные годы и четверти")
                    appendLine("• Контрольные на 30 дней вперёд и сетка недели Пн–Сб")
                    appendLine("• Помодоро-таймер и Live Updates на Android 16+ с выбором цвета")
                    appendLine("• Автопроверка обновлений с SHA-256 и предупреждением при её отсутствии")
                    appendLine("• Полный JSON/ZIP-бэкап с фото и импорт заметок из Markdown")
                }.trim(),
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        confirmButton = {
            TextButton(onClick = markSeen) {
                Text(stringResource(R.string.ui_ponyatno))
            }
        },
    )
}
