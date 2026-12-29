package ru.granit.diary.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp

/**
 * Определяет широкий (планшетный / складной) размер окна через WindowInfo.containerSize,
 * корректно работающий в split-screen и свободных окнах без deprecated Configuration.screenWidthDp.
 */
@Composable
fun rememberIsWideWindow(minWidthDp: Int = 840): Boolean {
    val containerSize = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current
    val widthDp = with(density) { containerSize.width.toDp() }
    return widthDp >= minWidthDp.dp
}
