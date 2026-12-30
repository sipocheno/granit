package ru.granit.diary.feature.diary

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import ru.granit.diary.BuildConfig
import ru.granit.diary.R
import ru.granit.diary.core.storage.prefs.AppStateStore
import ru.granit.diary.data.ReleaseNotes

/**
 * Одноразовое окно «Что нового» после обновления версии приложения.
 */
@Composable
internal fun WhatsNewDialogIfUpgraded() {
    val appStateStore = koinInject<AppStateStore>()
    val scope = rememberCoroutineScope()
    val currentVersion = BuildConfig.VERSION_NAME
    var visible by remember { mutableStateOf(false) }

    LaunchedEffect(currentVersion) {
        val lastSeen = appStateStore.getLastSeenVersion()
        if (lastSeen == null) {
            appStateStore.setLastSeenVersion(currentVersion)
        } else if (lastSeen != currentVersion) {
            visible = true
        }
    }

    if (!visible) return
    val entry = remember(currentVersion) { ReleaseNotes.forVersion(currentVersion) }
    val markSeen = {
        visible = false
        scope.launch { appStateStore.setLastSeenVersion(currentVersion) }
        Unit
    }
    AlertDialog(
        onDismissRequest = markSeen,
        title = { Text("Что нового в v${entry.version}") },
        text = {
            Text(
                text = entry.highlights.joinToString("\n") { "• $it" },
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
