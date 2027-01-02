package ru.granit.diary.provider.spb.session

import ru.granit.diary.core.model.contract.DiaryError

/**
 * Определяет истечение сессии ЕСИА (Госуслуги) или техработы портала СПб
 * по HTTP-статусу, заголовку Location и телу ответа.
 */
object SessionExpiredDetector {

    private val loginLocationMarkers = listOf(
        "esia.gosuslugi.ru",
        "/login",
        "/auth",
        "/signin",
        "openid-connect",
    )

    private val maintenanceLocationMarkers = listOf(
        "/maintenance",
        "maintenance",
        "tehraboty",
        "teh-raboty",
        "teh_raboty",
        "unavailable",
    )

    private val htmlLoginMarkers = listOf(
        "esia.gosuslugi.ru",
        "вход через госуслуги",
        "вход через есиа",
        "name=\"login\"",
        "id=\"login-form\"",
        "action=\"/login\"",
    )

    private val htmlMaintenanceMarkers = listOf(
        "технические работы",
        "ведутся работы",
        "сервис временно недоступен",
        "портал временно недоступен",
    )

    fun detectHttpError(
        statusCode: Int,
        locationHeader: String?,
        contentType: String?,
        bodyPreview: String,
    ): DiaryError? {
        val lowerType = contentType?.lowercase().orEmpty()
        val lowerBody = bodyPreview.take(4096).lowercase()
        if (statusCode == 401) {
            return DiaryError.SessionExpired
        }
        if (statusCode == 403) {
            return if (htmlMaintenanceMarkers.any { it in lowerBody }) {
                DiaryError.PortalMaintenance
            } else {
                DiaryError.SessionExpired
            }
        }
        if (statusCode == 429) {
            return DiaryError.PortalMaintenance
        }
        if (statusCode in 300..399) {
            val location = locationHeader?.lowercase().orEmpty()
            if (location.isBlank() || loginLocationMarkers.any { it in location }) {
                return DiaryError.SessionExpired
            }
            if (maintenanceLocationMarkers.any { it in location }) {
                return DiaryError.PortalMaintenance
            }
        }
        if (statusCode in 500..599) {
            return DiaryError.PortalMaintenance
        }
        val looksHtml = lowerType.contains("text/html") ||
            lowerBody.trimStart().startsWith("<!doctype html") ||
            lowerBody.trimStart().startsWith("<html")
        if (looksHtml) {
            return when {
                htmlMaintenanceMarkers.any { it in lowerBody } -> DiaryError.PortalMaintenance
                htmlLoginMarkers.any { it in lowerBody } -> DiaryError.SessionExpired
                else -> DiaryError.ParseError("Портал вернул HTML вместо JSON (HTTP $statusCode)")
            }
        }
        return null
    }
}
