package ru.granit.diary.core.model.contract

import kotlinx.coroutines.flow.Flow

/**
 * Сохранённые данные сессии портала (куки, токены или доп. поля провайдера).
 */
data class SessionCredentials(
    val providerId: String = PortalIds.SPB,
    val cookies: Map<String, String> = emptyMap(),
    val userAgent: String = "",
    val selectedStudentId: String? = null,
    val isDemoMode: Boolean = providerId == PortalIds.DEMO,
    val updatedAtEpochMillis: Long = 0L,
    val extras: Map<String, String> = emptyMap(),
) {
    val resolvedProviderId: String
        get() = if (isDemoMode) PortalIds.DEMO else providerId.ifBlank { PortalIds.SPB }

    val isAuthorized: Boolean
        get() = isDemoMode || cookies.isNotEmpty() || extras.containsKey(EXTRA_ACCESS_TOKEN)

    companion object {
        const val EXTRA_ACCESS_TOKEN = "access_token"
        const val EXTRA_REFRESH_TOKEN = "refresh_token"
        const val EXTRA_BASE_URL = "base_url"
    }
}

/**
 * Контракт зашифрованного хранилища сессии.
 */
interface SessionStorage {
    val sessionFlow: Flow<SessionCredentials?>

    suspend fun getSession(): SessionCredentials?

    suspend fun saveSession(session: SessionCredentials)

    /** Атомарно заменяет сессию, только если она осталась прежней. */
    suspend fun compareAndSet(expected: SessionCredentials?, replacement: SessionCredentials?): Boolean

    suspend fun updateSelectedStudent(studentId: String)

    suspend fun clearSession()
}
