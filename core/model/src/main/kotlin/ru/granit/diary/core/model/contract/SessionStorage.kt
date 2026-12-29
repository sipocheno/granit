package ru.granit.diary.core.model.contract

import kotlinx.coroutines.flow.Flow

/**
 * Сохранённые данные сессии ЕСИА / портала СПб или признак демо-режима.
 */
data class SessionCredentials(
    val cookies: Map<String, String> = emptyMap(),
    val userAgent: String = "",
    val selectedStudentId: String? = null,
    val isDemoMode: Boolean = false,
    val updatedAtEpochMillis: Long = 0L,
) {
    val isAuthorized: Boolean
        get() = isDemoMode || cookies.isNotEmpty()
}

/**
 * Контракт зашифрованного хранилища сессии.
 */
interface SessionStorage {
    val sessionFlow: Flow<SessionCredentials?>

    suspend fun getSession(): SessionCredentials?

    suspend fun saveSession(session: SessionCredentials)

    suspend fun updateSelectedStudent(studentId: String)

    suspend fun clearSession()
}
