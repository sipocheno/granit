package ru.granit.diary.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import ru.granit.diary.R
import ru.granit.diary.core.model.calculator.WorkTypeWeights
import ru.granit.diary.core.storage.prefs.UserPreferences
import ru.granit.diary.ui.theme.tabular

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WeightsSection(
    prefs: UserPreferences,
    workTypes: List<String>,
    hasGradeWeightOverrides: Boolean,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onSetWeight: (typeName: String, weight: Double) -> Unit,
    onResetWeights: () -> Unit,
) {
    SettingsGroupCard(title = stringResource(R.string.settings_section_weights)) {
        Text(
            text = stringResource(R.string.settings_weights_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val previewList = if (expanded) workTypes else workTypes.take(5)
        previewList.forEach { typeName ->
            val normKey = WorkTypeWeights.normalize(typeName)
            val hasExplicitOverride = normKey in prefs.workTypeWeights
            val selectedWeight = prefs.workTypeWeights[normKey]
                ?: if (prefs.useDefaultTypeWeights) WorkTypeWeights.defaultWeightFor(typeName) else 1.0
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = typeName,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = WorkTypeWeights.formatWeight(selectedWeight),
                        style = MaterialTheme.typography.labelLarge.tabular().copy(fontWeight = FontWeight.Bold),
                        color = if (hasExplicitOverride || abs(selectedWeight - 1.0) > 0.01) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    WorkTypeWeights.PRESET_WEIGHTS.forEach { preset ->
                        FilterChip(
                            selected = abs(selectedWeight - preset) < 0.01,
                            onClick = { onSetWeight(typeName, preset) },
                            label = {
                                Text(
                                    text = WorkTypeWeights.formatWeight(preset),
                                    style = MaterialTheme.typography.labelMedium.tabular(),
                                )
                            },
                        )
                    }
                }
            }
            if (typeName != previewList.last()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (workTypes.size > 5) {
                TextButton(onClick = onToggleExpanded) {
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                    )
                    Text(if (expanded) "Свернуть" else "Показать все (${workTypes.size})")
                }
            }
            if (prefs.workTypeWeights.isNotEmpty() || prefs.useDefaultTypeWeights || hasGradeWeightOverrides) {
                TextButton(onClick = onResetWeights) {
                    Text(stringResource(R.string.settings_weights_reset))
                }
            }
        }
    }
}
