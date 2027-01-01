package ru.granit.diary.feature.homework

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import ru.granit.diary.R
import ru.granit.diary.core.model.entity.Homework
import ru.granit.diary.sync.NotificationHelper
import ru.granit.diary.ui.theme.tabular

/**
 * Диалог фокуса (Помодоро) с дублированием прогресса в компактном постоянном
 * уведомлении (поддерживает Android 16+ Live Updates / Promoted Notifications).
 */
@Composable
internal fun PomodoroDialog(
    homework: Homework,
    onComplete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val helper = remember(context) { NotificationHelper(context.applicationContext) }
    var totalSeconds by rememberSaveable(homework.id) { mutableIntStateOf(25 * 60) }
    var remainingMillis by rememberSaveable(homework.id) { mutableLongStateOf(25 * 60 * 1000L) }
    var deadlineMillis by rememberSaveable(homework.id) { mutableStateOf<Long?>(null) }
    val running = deadlineMillis != null
    val currentOnComplete by rememberUpdatedState(onComplete)

    val remainingSeconds = ((remainingMillis + 999L) / 1000L).toInt()
    val mm = (remainingSeconds / 60).toString().padStart(2, '0')
    val ss = (remainingSeconds % 60).toString().padStart(2, '0')

    LaunchedEffect(homework.id, deadlineMillis) {
        val deadline = deadlineMillis
        if (deadline == null) {
            helper.cancelPomodoroNotification()
            return@LaunchedEffect
        }
        while (deadlineMillis == deadline) {
            val millis = (deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
            remainingMillis = millis
            if (millis == 0L) {
                deadlineMillis = null
                helper.cancelPomodoroNotification()
                currentOnComplete()
                return@LaunchedEffect
            }
            val seconds = ((millis + 999L) / 1000L).toInt()
            val pct = (((totalSeconds - seconds) * 100f) / totalSeconds.coerceAtLeast(1)).toInt()
            val curMm = (seconds / 60).toString().padStart(2, '0')
            val curSs = (seconds % 60).toString().padStart(2, '0')
            helper.updatePomodoroNotification(
                subjectName = homework.subjectName,
                remainingText = "$curMm:$curSs",
                progressPercent = pct,
            )
            delay((millis - 1L) % 1000L + 1L)
        }
    }

    DisposableEffect(helper, homework.id) {
        onDispose {
            helper.cancelPomodoroNotification()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Фокус: ${homework.subjectName}") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "$mm:$ss",
                    style = MaterialTheme.typography.displayMedium.tabular().copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = homework.text,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(15, 25, 40).forEach { mins ->
                        FilterChip(
                            selected = totalSeconds == mins * 60,
                            onClick = {
                                deadlineMillis = null
                                helper.cancelPomodoroNotification()
                                totalSeconds = mins * 60
                                remainingMillis = mins * 60 * 1000L
                            },
                            label = { Text("$mins мин") },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val now = SystemClock.elapsedRealtime()
                val deadline = deadlineMillis
                if (deadline != null) {
                    remainingMillis = (deadline - now).coerceAtLeast(0L)
                    deadlineMillis = null
                    if (remainingMillis == 0L) {
                        helper.cancelPomodoroNotification()
                        currentOnComplete()
                    }
                } else if (remainingMillis > 0L) {
                    deadlineMillis = now + remainingMillis
                }
            }) {
                Text(if (running) "Пауза" else "Старт")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_cancel))
                }
                TextButton(onClick = onComplete) {
                    Text(stringResource(R.string.ui_gotovo))
                }
            }
        },
    )
}
