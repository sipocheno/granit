package ru.granit.diary.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import ru.granit.diary.core.model.calculator.AcademicCalendarSnapshot
import ru.granit.diary.core.model.calculator.RussianPlural
import ru.granit.diary.core.model.entity.Period
import ru.granit.diary.data.DateFormatting
import ru.granit.diary.ui.theme.tabular
import androidx.compose.ui.res.stringResource
import ru.granit.diary.R

/**
 * Визуальная шкала учебного года, обратный отсчёт до конца периода и ближайших каникул.
 */
@Composable
fun AcademicCalendarCard(
    calendar: AcademicCalendarSnapshot,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val vacColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f)
    val totalDays = ChronoUnit.DAYS.between(calendar.yearStart, calendar.yearEnd).coerceAtLeast(1L).toFloat()

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.ui_uchebnyy_god_i_kanikuly),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                )
                Text(
                    text = "${(calendar.yearProgress * 100).toInt()}%",
                    style = MaterialTheme.typography.labelLarge.tabular().copy(fontWeight = FontWeight.Bold),
                    color = primary,
                )
            }

            // Горизонтальная шкала с каникулами и текущей точкой
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(14.dp),
            ) {
                val h = size.height
                val w = size.width
                drawRoundRect(
                    color = track,
                    size = Size(w, h),
                    cornerRadius = CornerRadius(h / 2f, h / 2f),
                )
                drawRoundRect(
                    color = primary.copy(alpha = 0.8f),
                    size = Size((w * calendar.yearProgress).coerceIn(0f, w), h),
                    cornerRadius = CornerRadius(h / 2f, h / 2f),
                )
                calendar.vacations.forEach { v ->
                    val startFrac = (ChronoUnit.DAYS.between(calendar.yearStart, v.startDate).toFloat() / totalDays).coerceIn(0f, 1f)
                    val endFrac = (ChronoUnit.DAYS.between(calendar.yearStart, v.endDate).toFloat() / totalDays).coerceIn(0f, 1f)
                    if (endFrac > startFrac) {
                        drawRoundRect(
                            color = vacColor,
                            topLeft = Offset(w * startFrac, 0f),
                            size = Size(w * (endFrac - startFrac), h),
                            cornerRadius = CornerRadius(4f, 4f),
                        )
                    }
                }
                val markerX = (w * calendar.yearProgress).coerceIn(4f, w - 4f)
                drawCircle(
                    color = primary,
                    radius = h * 0.55f,
                    center = Offset(markerX, h / 2f),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                calendar.currentAcademicPeriod?.let { current ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.weight(1f),
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = current.title,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = calendar.daysUntilPeriodEnd?.let { "Ещё ${RussianPlural.days(it)}" } ?: "—",
                                style = MaterialTheme.typography.titleSmall.tabular().copy(fontWeight = FontWeight.Bold),
                            )
                        }
                    }
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.weight(1f),
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = if (calendar.activeVacation != null) "Сейчас каникулы" else "До каникул",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        val activeVac = calendar.activeVacation
                        val daysUntilVac = calendar.daysUntilVacation
                        val vacLabel = when {
                            activeVac != null -> activeVac.title
                            daysUntilVac != null -> RussianPlural.days(daysUntilVac)
                            else -> "—"
                        }
                        Text(
                            text = vacLabel,
                            style = MaterialTheme.typography.titleSmall.tabular().copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.tertiary,
                            maxLines = 1,
                        )
                    }
                }
            }

            if (calendar.vacations.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    calendar.vacations.forEach { v ->
                        VacationRow(v)
                    }
                }
            }
        }
    }
}

@Composable
fun VacationListCard(
    vacations: List<Period>,
    modifier: Modifier = Modifier,
    today: LocalDate = ru.granit.diary.data.AppClock.today.value,
) {
    if (vacations.isEmpty()) return
    val relevant = vacations.filter { !it.endDate.isBefore(today) }.ifEmpty { vacations }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.ui_kanikuly),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            )
            relevant.forEach { v ->
                VacationRow(v)
            }
        }
    }
}

@Composable
private fun VacationRow(vacation: Period) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = vacation.title,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "${DateFormatting.dayMonthShort(vacation.startDate)} — ${DateFormatting.dayMonthShort(vacation.endDate)}",
            style = MaterialTheme.typography.labelSmall.tabular(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
