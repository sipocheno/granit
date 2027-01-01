package ru.granit.diary.feature.settings

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ru.granit.diary.R
import ru.granit.diary.core.storage.prefs.UserPreferences
import ru.granit.diary.data.DateFormatting
import ru.granit.diary.data.SubjectOption
import ru.granit.diary.sync.NotificationHelper

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NotificationsSection(
    prefs: UserPreferences,
    subjects: List<SubjectOption>,
    subjectSoundsExpanded: Boolean,
    onToggleSubjectSounds: () -> Unit,
    onPickSubjectSound: (SubjectOption) -> Unit,
    onEditQuietStart: () -> Unit,
    onEditQuietEnd: () -> Unit,
    viewModel: SettingsViewModel,
) {
    SettingsGroupCard(title = stringResource(R.string.settings_section_notifications)) {
        SwitchRow(
            title = stringResource(R.string.settings_notifications_enabled),
            subtitle = stringResource(R.string.settings_notifications_desc),
            checked = prefs.notificationsEnabled,
            onCheckedChange = viewModel::setNotificationsEnabled,
        )

        if (prefs.notificationsEnabled) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                FilterChip(
                    selected = prefs.notifyNewGrades,
                    onClick = { viewModel.setNotifyNewGrades(!prefs.notifyNewGrades) },
                    label = { Text(stringResource(R.string.settings_notify_grades)) },
                )
                FilterChip(
                    selected = prefs.notifyRemarks,
                    onClick = { viewModel.setNotifyRemarks(!prefs.notifyRemarks) },
                    label = { Text(stringResource(R.string.settings_notify_remarks)) },
                )
                FilterChip(
                    selected = prefs.notifyNewHomework,
                    onClick = { viewModel.setNotifyNewHomework(!prefs.notifyNewHomework) },
                    label = { Text(stringResource(R.string.settings_notify_homework)) },
                )
                FilterChip(
                    selected = prefs.notifyScheduleChanges,
                    onClick = { viewModel.setNotifyScheduleChanges(!prefs.notifyScheduleChanges) },
                    label = { Text(stringResource(R.string.settings_notify_schedule)) },
                )
            }
            if (prefs.notifyNewGrades) {
                Text(
                    stringResource(R.string.ui_porog_uvedomleniy_ob_otsenkah),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    listOf(null to "Все", 4 to "≤ 4", 3 to "≤ 3", 2 to "≤ 2", 1 to "Только 1").forEach { (limit, label) ->
                        FilterChip(
                            selected = prefs.notifyGradeMaxValue == limit,
                            onClick = { viewModel.setNotifyGradeMaxValue(limit) },
                            label = { Text(label) },
                        )
                    }
                }
            }
            if (prefs.notifyNewGrades && subjects.isNotEmpty()) {
                TextButton(
                    onClick = onToggleSubjectSounds,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.NotificationsActive, contentDescription = null)
                    Text(
                        text = if (subjectSoundsExpanded) "  Скрыть звуки по предметам" else "  Приоритет и звуки по предметам",
                        modifier = Modifier.weight(1f),
                    )
                }
                if (subjectSoundsExpanded) {
                    subjects.forEach { subj ->
                        val isPriority = subj.id in prefs.prioritySubjects
                        val hasCustomSound = !prefs.subjectNotificationSounds[subj.id].isNullOrBlank()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = subj.name,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = { viewModel.togglePrioritySubject(subj.id) }) {
                                Icon(
                                    imageVector = if (isPriority) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                    contentDescription = if (isPriority) "Убрать приоритет" else "Сделать приоритетным",
                                    tint = if (isPriority) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            FilterChip(
                                selected = hasCustomSound,
                                onClick = { onPickSubjectSound(subj) },
                                label = { Text(if (hasCustomSound) "Свой звук" else "Звук") },
                            )
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

        TextButton(
            onClick = viewModel::sendTestNotification,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.ui_otpravit_testovoe_uvedomlenie), modifier = Modifier.fillMaxWidth())
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResource(R.string.ui_nadezhnaya_rabota_v_fone),
                style = MaterialTheme.typography.labelLarge,
            )
            val manufacturer = Build.MANUFACTURER.lowercase()
            val oemHint = when {
                "xiaomi" in manufacturer || "redmi" in manufacturer || "poco" in manufacturer ->
                    "На Xiaomi/HyperOS откройте «Экономия заряда» → «Нет ограничений» и включите «Автозапуск», чтобы уведомления и будильники не отключались."
                "samsung" in manufacturer ->
                    "На Samsung добавьте «Гранит» в «Неспящие приложения» и выберите «Без ограничений» в разделе Батарея."
                "huawei" in manufacturer || "honor" in manufacturer ->
                    "На Huawei/Honor отключите автоматическое управление запуском для «Гранита» в разделе Батарея."
                "realme" in manufacturer || "oppo" in manufacturer || "oneplus" in manufacturer || "vivo" in manufacturer ->
                    "Разрешите фоновую активность и автозапуск для «Гранита» в настройках батареи."
                else ->
                    "Если уведомления приходят с задержкой, выберите «Без ограничений» для расхода батареи в настройках системы."
            }
            Text(
                text = oemHint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(
                onClick = viewModel::openBatteryOptimizationSettings,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.ui_otkryt_nastroyki_prilozheniya_i_bata), modifier = Modifier.fillMaxWidth())
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

        SwitchRow(
            title = stringResource(R.string.settings_live_timer),
            subtitle = stringResource(R.string.settings_live_timer_desc),
            checked = prefs.liveLessonTimerEnabled,
            onCheckedChange = viewModel::setLiveLessonTimer,
        )
        if (prefs.liveLessonTimerEnabled) {
            val timerContext = LocalContext.current
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                listOf(
                    "Синий" to 0xFF2563EB.toInt(),
                    "Зелёный" to 0xFF16A34A.toInt(),
                    "Оранжевый" to 0xFFD65D0E.toInt(),
                    "Фиолетовый" to 0xFF7E22CE.toInt(),
                ).forEach { (label, argb) ->
                    FilterChip(
                        selected = prefs.lessonTimerAccentArgb == argb,
                        onClick = { viewModel.setLessonTimerAccentArgb(argb) },
                        label = { Text(label, maxLines = 1) },
                    )
                }
            }
            if (Build.VERSION.SDK_INT >= 36) {
                val promoted = remember(timerContext) {
                    NotificationHelper(timerContext.applicationContext).canPostPromotedNotifications()
                }
                Text(
                    text = if (promoted) {
                        "Live Updates / Promoted Notifications доступны"
                    } else {
                        "Разрешите Live Updates в настройках уведомлений системы"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

        SwitchRow(
            title = "Виджет ДЗ: только невыполненные",
            subtitle = "Скрывать отмеченные задания в виджете «Домашка»",
            checked = prefs.widgetShowOnlyUndoneHomework,
            onCheckedChange = viewModel::setWidgetShowOnlyUndoneHomework,
        )

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

        SwitchRow(
            title = stringResource(R.string.settings_morning_briefing),
            subtitle = stringResource(
                R.string.settings_morning_briefing_desc,
                prefs.morningBriefingMinutesBefore,
            ),
            checked = prefs.morningBriefingEnabled,
            onCheckedChange = { viewModel.setMorningBriefing(it) },
        )
        if (prefs.morningBriefingEnabled) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(30, 45, 60).forEach { mins ->
                    FilterChip(
                        selected = prefs.morningBriefingMinutesBefore == mins,
                        onClick = { viewModel.setMorningBriefing(true, mins) },
                        label = { Text(stringResource(R.string.settings_briefing_minutes, mins)) },
                    )
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

        SwitchRow(
            title = stringResource(R.string.settings_evening_digest),
            subtitle = stringResource(R.string.settings_evening_digest_desc),
            checked = prefs.eveningDigestEnabled,
            onCheckedChange = { viewModel.setEveningDigest(it) },
        )
        if (prefs.eveningDigestEnabled) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(18 * 60, 19 * 60, 20 * 60).forEach { mins ->
                    FilterChip(
                        selected = prefs.eveningDigestMinutes == mins,
                        onClick = { viewModel.setEveningDigest(true, mins) },
                        label = { Text(DateFormatting.formatMinutesOfDay(mins)) },
                    )
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

        Text(stringResource(R.string.settings_sync_interval), style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(30 to "30 мин", 60 to "1 ч", 180 to "3 ч").forEach { (mins, label) ->
                FilterChip(
                    selected = prefs.syncIntervalMinutes == mins,
                    onClick = { viewModel.setSyncIntervalMinutes(mins) },
                    label = { Text(label) },
                )
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

        SwitchRow(
            title = stringResource(R.string.settings_quiet_hours),
            subtitle = stringResource(
                R.string.settings_quiet_hours_desc,
                DateFormatting.formatMinutesOfDay(prefs.quietHoursStartMinutes),
                DateFormatting.formatMinutesOfDay(prefs.quietHoursEndMinutes),
            ),
            checked = prefs.quietHoursEnabled,
            onCheckedChange = viewModel::setQuietHoursEnabled,
        )
        if (prefs.quietHoursEnabled) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = false,
                    onClick = onEditQuietStart,
                    label = { Text("С ${DateFormatting.formatMinutesOfDay(prefs.quietHoursStartMinutes)}") },
                )
                FilterChip(
                    selected = false,
                    onClick = onEditQuietEnd,
                    label = { Text("До ${DateFormatting.formatMinutesOfDay(prefs.quietHoursEndMinutes)}") },
                )
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

        SwitchRow(
            title = stringResource(R.string.settings_quiet_during_lessons),
            subtitle = stringResource(R.string.settings_quiet_during_lessons_desc),
            checked = prefs.quietDuringLessonsEnabled,
            onCheckedChange = viewModel::setQuietDuringLessons,
        )
    }
}
