package ru.granit.diary.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate
import ru.granit.diary.R
import ru.granit.diary.core.model.entity.BellPresets
import ru.granit.diary.core.model.entity.BellSlot
import ru.granit.diary.core.storage.prefs.UserPreferences
import ru.granit.diary.data.AppClock
import ru.granit.diary.data.DateFormatting
import ru.granit.diary.ui.theme.tabular

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BellsSection(
    prefs: UserPreferences,
    bellProfileDates: Map<Long, String>,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onOpenDatePicker: () -> Unit,
    onSetBellProfileForToday: (String?) -> Unit,
    onSetSaturdayProfileId: (String?) -> Unit,
    onSetBellProfileForDate: (LocalDate, String?) -> Unit,
    onSetCustomBellsEnabled: (Boolean) -> Unit,
    onApplyBellPreset: (List<BellSlot>) -> Unit,
    onSetBellDurations: (lessonMinutes: Int, breakMinutes: Int) -> Unit,
    onShiftBellSlot: (number: Int, deltaMinutes: Int) -> Unit,
) {
    SettingsGroupCard(title = stringResource(R.string.settings_section_bells)) {
        val todayDate by AppClock.today.collectAsStateWithLifecycle()
        val todayOverrideId = bellProfileDates[todayDate.toEpochDay()]
        val defaultProfile = prefs.bellProfiles.firstOrNull { it.isDefault } ?: prefs.bellProfiles.firstOrNull()
        val activeTodayProfile = prefs.bellProfiles.firstOrNull { it.id == todayOverrideId } ?: defaultProfile

        Text(
            text = stringResource(R.string.ui_profil_zvonkov_na_segodnya),
            style = MaterialTheme.typography.labelLarge,
        )
        if (activeTodayProfile != null) {
            Text(
                text = "Сейчас: ${activeTodayProfile.displayName()} (${activeTodayProfile.shortScheduleSummary()})",
                style = MaterialTheme.typography.bodySmall.tabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            FilterChip(
                selected = todayOverrideId == null,
                onClick = { onSetBellProfileForToday(null) },
                label = { Text(stringResource(R.string.action_reset)) },
            )
            prefs.bellProfiles.forEach { profile ->
                FilterChip(
                    selected = todayOverrideId == profile.id,
                    onClick = { onSetBellProfileForToday(profile.id) },
                    label = { Text(profile.displayName()) },
                )
            }
        }

        val activeSaturdayProfile = prefs.bellProfiles.firstOrNull { it.id == prefs.saturdayProfileId } ?: defaultProfile
        Text(
            text = stringResource(R.string.ui_profil_dlya_subboty),
            style = MaterialTheme.typography.labelLarge,
        )
        Text(
            text = buildString {
                append("Применяется автоматически каждую субботу")
                if (activeSaturdayProfile != null) {
                    append(": ${activeSaturdayProfile.displayName()} (${activeSaturdayProfile.shortScheduleSummary()})")
                }
            },
            style = MaterialTheme.typography.bodySmall.tabular(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            FilterChip(
                selected = prefs.saturdayProfileId == null,
                onClick = { onSetSaturdayProfileId(null) },
                label = { Text(stringResource(R.string.ui_obychnyy)) },
            )
            prefs.bellProfiles
                .filter { !it.isDefault }
                .forEach { profile ->
                    FilterChip(
                        selected = prefs.saturdayProfileId == profile.id,
                        onClick = { onSetSaturdayProfileId(profile.id) },
                        label = { Text(profile.displayName()) },
                    )
                }
        }

        TextButton(
            onClick = onOpenDatePicker,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Rounded.DateRange, contentDescription = null)
            Text(stringResource(R.string.ui_naznachit_profil_na_datu_iz_kalendar), modifier = Modifier.weight(1f))
        }
        if (bellProfileDates.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                bellProfileDates.forEach { (epochDay, profileId) ->
                    val date = LocalDate.ofEpochDay(epochDay)
                    val profileName = prefs.bellProfiles.firstOrNull { it.id == profileId }?.displayName() ?: profileId
                    FilterChip(
                        selected = true,
                        onClick = { onSetBellProfileForDate(date, null) },
                        label = { Text("${DateFormatting.dayMonthShort(date)}: $profileName") },
                        trailingIcon = {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Удалить дату",
                                modifier = Modifier.padding(start = 2.dp).size(14.dp),
                            )
                        },
                    )
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

        SwitchRow(
            title = stringResource(R.string.settings_custom_bells),
            subtitle = stringResource(R.string.settings_custom_bells_desc),
            checked = prefs.customBellsEnabled,
            onCheckedChange = onSetCustomBellsEnabled,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            FilterChip(
                selected = prefs.customBellsEnabled && prefs.customBells == BellPresets.STANDARD,
                onClick = { onApplyBellPreset(BellPresets.STANDARD) },
                label = { Text(stringResource(R.string.ui_obychnye_45_min)) },
            )
            FilterChip(
                selected = prefs.customBellsEnabled && prefs.customBells == BellPresets.SHORTENED,
                onClick = { onApplyBellPreset(BellPresets.SHORTENED) },
                label = { Text(stringResource(R.string.ui_sokraschennye_35_min)) },
            )
            FilterChip(
                selected = prefs.customBellsEnabled && prefs.customBells == BellPresets.SECOND_SHIFT,
                onClick = { onApplyBellPreset(BellPresets.SECOND_SHIFT) },
                label = { Text(stringResource(R.string.ui_vtoraya_smena)) },
            )
        }
        if (prefs.customBellsEnabled) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.ui_dlitelnost_uroka), style = MaterialTheme.typography.bodyMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { onSetBellDurations(prefs.customBellDurationMinutes - 5, prefs.customBreakDurationMinutes) }) {
                        Icon(Icons.Rounded.Remove, contentDescription = "Короче на 5 мин")
                    }
                    Text("${prefs.customBellDurationMinutes} мин", style = MaterialTheme.typography.labelLarge.tabular().copy(fontWeight = FontWeight.SemiBold))
                    IconButton(onClick = { onSetBellDurations(prefs.customBellDurationMinutes + 5, prefs.customBreakDurationMinutes) }) {
                        Icon(Icons.Rounded.Add, contentDescription = "Длиннее на 5 мин")
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.ui_peremena), style = MaterialTheme.typography.bodyMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { onSetBellDurations(prefs.customBellDurationMinutes, prefs.customBreakDurationMinutes - 5) }) {
                        Icon(Icons.Rounded.Remove, contentDescription = "Короче на 5 мин")
                    }
                    Text("${prefs.customBreakDurationMinutes} мин", style = MaterialTheme.typography.labelLarge.tabular().copy(fontWeight = FontWeight.SemiBold))
                    IconButton(onClick = { onSetBellDurations(prefs.customBellDurationMinutes, prefs.customBreakDurationMinutes + 5) }) {
                        Icon(Icons.Rounded.Add, contentDescription = "Длиннее на 5 мин")
                    }
                }
            }
            TextButton(onClick = onToggleExpanded) {
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                )
                Text(if (expanded) "Скрыть уроки" else "Настроить каждый урок")
            }
            if (expanded) {
                prefs.customBells.forEach { slot ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "${slot.number} урок",
                            style = MaterialTheme.typography.bodyMedium.tabular(),
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { onShiftBellSlot(slot.number, -5) }) {
                                Icon(Icons.Rounded.Remove, contentDescription = "Раньше на 5 мин")
                            }
                            Text(
                                text = "${DateFormatting.formatMinutesOfDay(slot.startMinutes)}–${DateFormatting.formatMinutesOfDay(slot.endMinutes)}",
                                style = MaterialTheme.typography.labelLarge.tabular().copy(fontWeight = FontWeight.SemiBold),
                            )
                            IconButton(onClick = { onShiftBellSlot(slot.number, 5) }) {
                                Icon(Icons.Rounded.Add, contentDescription = "Позже на 5 мин")
                            }
                        }
                    }
                }
            }
        }
    }
}
