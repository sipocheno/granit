package ru.granit.diary.ui.components

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarVisuals
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val DEFAULT_SNACKBAR_TIMEOUT_MS = 4_500L

private data class AutoDismissVisuals(
    override val message: String,
    override val actionLabel: String?,
    override val withDismissAction: Boolean,
    override val duration: SnackbarDuration,
) : SnackbarVisuals

/**
 * Показывает snackbar с гарантированным автозакрытием (~4,5 с), в том числе с кнопкой действия
 * и при активных сервисах доступности, которые растягивают стандартный таймаут M3.
 */
suspend fun SnackbarHostState.showAutoDismissSnackbar(
    message: String,
    actionLabel: String? = null,
    withDismissAction: Boolean = false,
    timeoutMillis: Long = DEFAULT_SNACKBAR_TIMEOUT_MS,
): SnackbarResult = coroutineScope {
    val visuals = AutoDismissVisuals(
        message = message,
        actionLabel = actionLabel,
        withDismissAction = withDismissAction,
        duration = SnackbarDuration.Short,
    )
    currentSnackbarData?.dismiss()
    val timer = launch {
        delay(timeoutMillis)
        currentSnackbarData?.let { active ->
            if (active.visuals === visuals) {
                active.dismiss()
            }
        }
    }
    try {
        showSnackbar(visuals)
    } finally {
        timer.cancel()
    }
}
