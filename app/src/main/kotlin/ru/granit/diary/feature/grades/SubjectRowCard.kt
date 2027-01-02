package ru.granit.diary.feature.grades

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.ArrowDropUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.granit.diary.R
import ru.granit.diary.core.model.calculator.BorderStatus
import ru.granit.diary.navigation.granitSharedBounds
import ru.granit.diary.ui.components.AverageBadge
import ru.granit.diary.ui.theme.LocalGradePalette
import ru.granit.diary.ui.theme.tabular

@Composable
internal fun SubjectRowCard(
    row: SubjectGradeRow,
    threshold: Double,
    onClick: () -> Unit,
) {
    val palette = LocalGradePalette.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = row.subjectName,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.granitSharedBounds("subject_${row.subjectId}"),
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    row.grades.forEach { grade ->
                        MiniGradeChip(
                            rawValue = grade.rawValue,
                            numericValue = grade.value,
                        )
                    }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                row.finalGrade?.let { final ->
                    val finalPair = palette.forGrade(final.value)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(finalPair.container.copy(alpha = 0.7f))
                            .padding(horizontal = 7.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Итог ${final.rawValue}",
                            style = MaterialTheme.typography.labelSmall.tabular().copy(
                                fontWeight = FontWeight.Bold,
                            ),
                            color = finalPair.content,
                            maxLines = 1,
                        )
                    }
                }
                when (row.borderStatus) {
                    BorderStatus.CHANCE_UP -> Icon(
                        imageVector = Icons.Rounded.ArrowDropUp,
                        contentDescription = stringResource(R.string.grades_chance_desc),
                        tint = palette.five.content,
                        modifier = Modifier.size(20.dp),
                    )
                    BorderStatus.RISK_DOWN -> Icon(
                        imageVector = Icons.Rounded.ArrowDropDown,
                        contentDescription = stringResource(R.string.grades_risk_desc),
                        tint = palette.three.content,
                        modifier = Modifier.size(20.dp),
                    )
                    BorderStatus.STABLE -> Unit
                }
                AverageBadge(
                    average = row.average,
                    threshold = threshold,
                )
            }
        }
    }
}

@Composable
private fun MiniGradeChip(
    rawValue: String,
    numericValue: Int?,
) {
    val palette = LocalGradePalette.current
    val pair = palette.forRawGrade(rawValue, numericValue)
    Box(
        modifier = Modifier
            .height(24.dp)
            .defaultMinSize(minWidth = 24.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(pair.container)
            .padding(horizontal = if (rawValue.length > 2) 6.dp else 0.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = rawValue,
            style = MaterialTheme.typography.labelSmall.tabular().copy(
                fontWeight = FontWeight.Bold,
            ),
            color = pair.content,
            maxLines = 1,
        )
    }
}
