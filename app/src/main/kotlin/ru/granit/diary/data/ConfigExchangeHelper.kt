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
        val file = File(dir, "granit_school_config_${AppClock.today.value}_${java.util.UUID.randomUUID()}.json")
        file.writeText(json.encodeToString(payload), Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(context, ExportManager.authority(context), file)
        return ExportManager.exportedFromUri(file, uri, "application/json", "Конфиг звонков и весов")
    }

    fun parseConfig(rawJson: String): Result<SharedSchoolConfig> = runCatching {
        val fields = json.parseToJsonElement(rawJson) as? kotlinx.serialization.json.JsonObject
            ?: error("Неверный формат настроек")
        require(fields.keys.containsAll(setOf("version", "roundingThreshold", "workTypeWeights", "customBellsEnabled")))
        json.decodeFromString<SharedSchoolConfig>(rawJson).also { cfg ->
            require(cfg.version == 1 && cfg.roundingThreshold in 4.50..4.85)
            require(cfg.workTypeWeights.all { (key, weight) -> key.isNotBlank() && weight in 0.5..5.0 })
            require(cfg.customBellDurationMinutes in 25..60 && cfg.customBreakDurationMinutes in 5..30)
            fun validSlots(slots: List<BellSlot>): Boolean =
                slots.all { it.number > 0 && it.startMinutes in 0..1438 && it.endMinutes in (it.startMinutes + 1)..1439 } &&
                    slots.distinctBy { it.number }.size == slots.size &&
                    slots.sortedBy { it.number }.zipWithNext().all { (first, next) -> first.endMinutes <= next.startMinutes }

            require(validSlots(cfg.customBells) && cfg.bellProfiles.all { validSlots(it.slots) })
        }
    }

    fun readFromUri(context: Context, uri: Uri): Result<SharedSchoolConfig> = runCatching {
        val text = FileSaveHelper.readText(context, uri, 1024 * 1024)
        parseConfig(text).getOrThrow()
    }
}
