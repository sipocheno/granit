package ru.granit.diary.navigation

import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier

@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedTransitionScope = staticCompositionLocalOf<SharedTransitionScope?> { null }

val LocalGranitAnimatedScope = staticCompositionLocalOf<AnimatedContentScope?> { null }

/**
 * Безопасный модификатор container transform (sharedBounds) между экранами Navigation 3.
 * При отсутствии контекста перехода (в превью или тестах) возвращает исходный [Modifier].
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.granitSharedBounds(key: String): Modifier {
    val sharedScope = LocalSharedTransitionScope.current ?: return this
    val animatedScope = LocalGranitAnimatedScope.current ?: return this
    return with(sharedScope) {
        this@granitSharedBounds.sharedBounds(
            sharedContentState = rememberSharedContentState(key = key),
            animatedVisibilityScope = animatedScope,
            boundsTransform = { _, _ -> tween(durationMillis = 260) },
        )
    }
}
