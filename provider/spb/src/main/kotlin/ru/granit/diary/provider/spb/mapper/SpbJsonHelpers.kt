package ru.granit.diary.provider.spb.mapper

import java.security.MessageDigest
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/**
 * Вспомогательные функции толерантного разбора JSON-ответов портала СПб.
 */
internal object SpbJsonHelpers {
    val RU_LOCALE: Locale = Locale.forLanguageTag("ru-RU")

    val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
    }

    fun extractItems(raw: String): List<JsonObject> {
        val root = json.parseToJsonElement(raw)
        val dataNode = (root as? JsonObject)?.get("data") ?: root
        val arrayNode: JsonArray? = when (dataNode) {
            is JsonArray -> dataNode
            is JsonObject -> (dataNode["items"] as? JsonArray) ?: (dataNode["list"] as? JsonArray)
            else -> null
        }
        requireNotNull(arrayNode) { "Неизвестный формат списка" }
        return arrayNode.map { requireNotNull(it as? JsonObject) { "Неверная запись списка" } }
    }

    fun JsonObject.pickStr(vararg keys: String): String {
        for (key in keys) {
            val value = unwrapScalar(this[key])
            if (value.isNotBlank()) return value
        }
        return ""
    }

    fun JsonObject.pickBool(vararg keys: String): Boolean? {
        for (key in keys) {
            val el = this[key] ?: continue
            if (el is JsonPrimitive) {
                el.booleanOrNull?.let { return it }
                if (el.content == "1" || el.content.equals("true", true)) return true
                if (el.content == "0" || el.content.equals("false", true)) return false
            }
        }
        return null
    }

    fun unwrapScalar(el: JsonElement?): String = when (el) {
        null, JsonNull -> ""
        is JsonPrimitive -> el.content.trim()
        is JsonObject -> {
            val candidate = el["name"] ?: el["title"] ?: el["value"] ?: el["id"]
            if (candidate is JsonPrimitive) candidate.content.trim() else ""
        }
        else -> ""
    }

    fun stableId(prefix: String, seed: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(seed.toByteArray(Charsets.UTF_8))
        val hex = digest.take(8).joinToString("") { "%02x".format(it) }
        return "$prefix-$hex"
    }

    fun parseNumericGrade(raw: String): Int? =
        raw.trim().toIntOrNull()?.takeIf { it in 1..5 }

    fun normalizeRawMark(raw: String, numeric: Int?): String =
        numeric?.toString() ?: raw.trim().lowercase(RU_LOCALE)

    fun inferWeight(workType: String?): Double {
        val lower = workType?.lowercase(RU_LOCALE).orEmpty()
        return when {
            "контрольн" in lower || "итогов" in lower || "экзамен" in lower -> 2.0
            "лабораторн" in lower || "самостоятельн" in lower || "проверочн" in lower || "диктант" in lower -> 1.5
            else -> 1.0
        }
    }
}
