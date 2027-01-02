package ru.granit.diary.provider.spb.session

import java.time.ZoneId

/**
 * Константы и заголовки запросов к порталу dnevnik2.petersburgedu.ru.
 */
object SpbSessionConfig {
    val MOSCOW_ZONE: ZoneId = ZoneId.of("Europe/Moscow")
    const val BASE_URL = "https://dnevnik2.petersburgedu.ru"
    const val LOGIN_URL = "$BASE_URL/login"
    const val DEFAULT_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 15; Pixel 9) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    fun buildCookieHeader(cookies: Map<String, String>): String =
        cookies.entries
            .filter { it.key.isNotBlank() && it.value.isNotBlank() }
            .joinToString(separator = "; ") { (name, value) -> "$name=$value" }

    fun buildDefaultHeaders(
        cookies: Map<String, String>,
        userAgent: String,
    ): Map<String, String> = buildMap {
        put("Accept", "application/json, text/plain, */*")
        put("Accept-Language", "ru-RU,ru;q=0.9")
        put("Referer", "$BASE_URL/estimate")
        put("Origin", BASE_URL)
        put("X-Requested-With", "XMLHttpRequest")
        put("User-Agent", userAgent.ifBlank { DEFAULT_USER_AGENT })
        val cookieHeader = buildCookieHeader(cookies)
        if (cookieHeader.isNotEmpty()) {
            put("Cookie", cookieHeader)
        }
    }
}
