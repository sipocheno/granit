package ru.granit.diary.feature.settings

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.granit.diary.core.storage.prefs.UserPreferencesStore
import ru.granit.diary.data.ConfigExchangeHelper
import ru.granit.diary.data.ConfigQrHelper
import ru.granit.diary.data.ExportedFile
import ru.granit.diary.data.SharedSchoolConfig
import ru.granit.diary.sync.LessonAlarmScheduler
import ru.granit.diary.widget.WidgetUpdater

/**
 * Координатор экспорта/импорта настроек школы (звонки, суббота, веса, порог округления) через JSON и QR-код.
 */
internal class SchoolConfigCoordinator(
    private val appContext: Context,
    private val preferencesStore: UserPreferencesStore,
) {
    suspend fun exportToFile(): ExportedFile = withContext(Dispatchers.IO) {
        ConfigExchangeHelper.exportToFile(appContext, preferencesStore.getPreferences())
    }

    suspend fun generateQr(): Result<Bitmap> = withContext(Dispatchers.Default) {
        ConfigQrHelper.renderQrBitmap(preferencesStore.getPreferences())
    }

    suspend fun importFromUri(uri: Uri): String {
        val res = withContext(Dispatchers.IO) {
            ConfigExchangeHelper.readFromUri(appContext, uri)
        }
        return applyImportedConfig(res, "Не удалось прочитать файл настроек школы")
    }

    suspend fun importFromQrUri(uri: Uri): String {
        val res = withContext(Dispatchers.IO) {
            ConfigQrHelper.decodeFromUri(appContext, uri)
        }
        return applyImportedConfig(res, "QR-код с настройками школы не распознан")
    }

    suspend fun importFromQrBitmap(bitmap: Bitmap): String {
        val res = withContext(Dispatchers.Default) {
            ConfigQrHelper.decodeFromBitmap(bitmap)
        }
        return applyImportedConfig(res, "QR-код с настройками школы не распознан")
    }

    private suspend fun applyImportedConfig(
        res: Result<SharedSchoolConfig>,
        errorText: String,
    ): String = res.fold(
        onSuccess = { cfg ->
            if (cfg.roundingThreshold.isFinite()) {
                preferencesStore.setRoundingThreshold(cfg.roundingThreshold.coerceIn(4.01, 4.99))
            }
            preferencesStore.resetWorkTypeWeights()
            cfg.workTypeWeights.forEach { (k, v) ->
                if (v.isFinite() && v > 0.0) {
                    preferencesStore.setWorkTypeWeight(k, v)
                }
            }
            if (cfg.bellProfiles.isNotEmpty()) {
                preferencesStore.saveBellProfiles(cfg.bellProfiles)
            }
            if (cfg.customBells.isNotEmpty()) {
                preferencesStore.setCustomBells(cfg.customBells)
            }
            preferencesStore.setCustomBellsEnabled(cfg.customBellsEnabled)
            preferencesStore.setCustomBellDurations(cfg.customBellDurationMinutes, cfg.customBreakDurationMinutes)
            preferencesStore.setSaturdayProfileId(cfg.saturdayProfileId)
            WidgetUpdater.refreshAll(appContext)
            LessonAlarmScheduler.scheduleNext(appContext)
            "Настройки звонков и весов импортированы"
        },
        onFailure = { errorText },
    )
}
