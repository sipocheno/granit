package ru.granit.diary.data

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.time.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import ru.granit.diary.core.model.entity.BellProfile
import ru.granit.diary.core.model.entity.BellSlot
import ru.granit.diary.core.storage.prefs.UserPreferences

@Serializable
data class SharedSchoolConfig(
    val version: Int = 1,
    val roundingThreshold: Double = 4.50,
    val workTypeWeights: Map<String, Double> = emptyMap(),
    val customBellsEnabled: Boolean = false,
    val customBells: List<BellSlot> = emptyList(),
    val customBellDurationMinutes: Int = 45,
    val customBreakDurationMinutes: Int = 10,
    val bellProfiles: List<BellProfile> = emptyList(),
    val saturdayProfileId: String? = null,
)

/**
 * Экспорт и импорт настроек школы (звонки + коэффициенты работ + порог округления)
 * без персональных данных — чтобы одноклассники могли обменяться конфигом файлом.
 */
object ConfigExchangeHelper {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    fun exportToFile(context: Context, prefs: UserPreferences): ExportedFile {
        val payload = SharedSchoolConfig(
            roundingThreshold = prefs.roundingThreshold,
            workTypeWeights = prefs.workTypeWeights,
            customBellsEnabled = prefs.customBellsEnabled,
            customBells = prefs.customBells,
            customBellDurationMinutes = prefs.customBellDurationMinutes,
            customBreakDurationMinutes = prefs.customBreakDurationMinutes,
            bellProfiles = prefs.bellProfiles,
            saturdayProfileId = prefs.saturdayProfileId,
        )
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "granit_school_config_${AppClock.today.value}.json")
        file.writeText(json.encodeToString(payload), Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(context, ExportManager.authority(context), file)
        return ExportManager.exportedFromUri(file, uri, "application/json", "Конфиг звонков и весов")
    }

    fun parseConfig(rawJson: String): Result<SharedSchoolConfig> = runCatching {
        json.decodeFromString<SharedSchoolConfig>(rawJson)
    }

    fun readFromUri(context: Context, uri: Uri): Result<SharedSchoolConfig> = runCatching {
        val text = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            ?: error("Пустой файл")
        json.decodeFromString<SharedSchoolConfig>(text)
    }
}
