package ru.granit.diary.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.granit.diary.data.DateFormatting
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
    val pair = palette.forRawGrade(rawValue, numericValue)
    val shape = RoundedCornerShape(9.dp)
    val strokeColor = pair.content.copy(alpha = 0.8f)

    Box(
        modifier = modifier
            .size(size)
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
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f),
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
