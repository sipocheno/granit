package ru.granit.diary.ui.theme

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/**
 * Переключение пресета иконки приложения через `activity-alias` без перезаписи `MainActivity`.
 */
object LauncherIconManager {
    const val PRESET_CLASSIC = "classic"
    const val PRESET_LIGHT = "light"
    const val PRESET_GRUVBOX = "gruvbox"

    private const val ALIAS_CLASSIC = "ru.granit.diary.MainActivityClassic"
    private const val ALIAS_LIGHT = "ru.granit.diary.MainActivityLight"
    private const val ALIAS_GRUVBOX = "ru.granit.diary.MainActivityGruvbox"

    fun apply(context: Context, preset: String) {
        val pm = context.packageManager
        val target = when (preset) {
            PRESET_LIGHT -> ALIAS_LIGHT
            PRESET_GRUVBOX -> ALIAS_GRUVBOX
            else -> ALIAS_CLASSIC
        }
        // Сначала включаем целевой alias, затем отключаем остальные, чтобы приложение всегда имело точку входа.
        pm.setComponentEnabledSetting(
            ComponentName(context.packageName, target),
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP,
        )
        listOf(ALIAS_CLASSIC, ALIAS_LIGHT, ALIAS_GRUVBOX)
            .filter { it != target }
            .forEach { alias ->
                pm.setComponentEnabledSetting(
                    ComponentName(context.packageName, alias),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP,
                )
            }
    }
}
