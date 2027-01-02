package ru.granit.diary.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.granit.diary.data.DateFormatting
import ru.granit.diary.ui.theme.LocalColorblindShapes
import ru.granit.diary.ui.theme.LocalGradePalette
import ru.granit.diary.ui.theme.tabular

/**
 * Компактный квадратный бейдж оценки (5/4/3/2 или н/б).
 * Поддерживает режимы «исключена» (зачёркнута) и «виртуальная» (пунктирная рамка).
 */
@Composable
fun GradeBadge(
    rawValue: String,
    numericValue: Int?,
    modifier: Modifier = Modifier,
    size: Dp = 30.dp,
    isExcluded: Boolean = false,
    isVirtual: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val palette = LocalGradePalette.current
    val useShapes = LocalColorblindShapes.current
    val pair = palette.forRawGrade(rawValue, numericValue)
    val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f) }
    val shape = if (useShapes) {
        when (numericValue) {
            5 -> CircleShape
            4 -> RoundedCornerShape(9.dp)
            3 -> CutCornerShape(7.dp)
            2 -> RoundedCornerShape(2.dp)
            1 -> CutCornerShape(50)
            else -> CutCornerShape(topStart = 9.dp, bottomEnd = 9.dp)
        }
    } else {
        RoundedCornerShape(9.dp)
    }
    val strokeColor = pair.content.copy(alpha = 0.8f)
    val a11yLabel = when {
        rawValue.trim() == "!" -> "Замечание"
        rawValue.trim().equals("н", ignoreCase = true) -> "Пропуск"
        rawValue.trim().equals("б", ignoreCase = true) -> "Болезнь"
        rawValue.trim().equals("уп", ignoreCase = true) -> "Уважительная причина"
        rawValue.trim().equals("о", ignoreCase = true) -> "Опоздание"
        rawValue.trim().startsWith("зач", ignoreCase = true) || rawValue.trim().equals("зч", ignoreCase = true) -> "Зачёт"
        rawValue.trim().startsWith("незач", ignoreCase = true) || rawValue.trim().equals("нз", ignoreCase = true) -> "Незачёт"
        rawValue.trim().startsWith("осв", ignoreCase = true) -> "Освобождён"
        isVirtual -> "Виртуальная оценка $rawValue"
        isExcluded -> "Исключённая оценка $rawValue"
        else -> "Оценка $rawValue"
    }

    Box(
        modifier = modifier
            .height(size)
            .defaultMinSize(minWidth = size)
            .semantics { contentDescription = a11yLabel }
            .clip(shape)
            .then(
                if (isVirtual) {
                    Modifier
                        .background(pair.container.copy(alpha = 0.45f))
                        .drawBehind {
                            drawRoundRect(
                                color = strokeColor,
                                style = Stroke(
                                    width = 1.6.dp.toPx(),
                                    pathEffect = dashEffect,
                                ),
                                cornerRadius = CornerRadius(9.dp.toPx(), 9.dp.toPx()),
                            )
                        }
                } else {
                    Modifier.background(pair.container)
                },
            )
            .alpha(if (isExcluded) 0.42f else 1f)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = rawValue,
            style = MaterialTheme.typography.labelLarge.tabular().copy(
                fontWeight = FontWeight.Bold,
                fontSize = if (size >= 38.dp) 17.sp else 14.sp,
                textDecoration = if (isExcluded) TextDecoration.LineThrough else TextDecoration.None,
            ),
            color = pair.content,
            maxLines = 1,
            modifier = if (rawValue.length > 2) Modifier.padding(horizontal = 6.dp) else Modifier,
        )
    }
}

/**
 * Цветной бейдж среднего балла с моноширинными цифрами (например, 4.67).
 */
@Composable
fun AverageBadge(
    average: Double?,
    threshold: Double,
    modifier: Modifier = Modifier,
) {
    val palette = LocalGradePalette.current
    val pair = palette.forAverage(average, threshold)
    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 54.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(pair.container)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (average != null) DateFormatting.formatAverage(average) else "—",
            style = MaterialTheme.typography.titleSmall.tabular().copy(
                fontWeight = FontWeight.Bold,
            ),
            color = pair.content,
            maxLines = 1,
        )
    }
}
