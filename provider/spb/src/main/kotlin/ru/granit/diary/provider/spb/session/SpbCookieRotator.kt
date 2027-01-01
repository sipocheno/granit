package ru.granit.diary.provider.spb.session

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ru.granit.diary.core.model.contract.SessionCredentials
import ru.granit.diary.core.model.contract.SessionStorage

/**
 * Потокобезопасное скользящее обновление Set-Cookie для портала СПб.
 * Мьютекс предотвращает потерю свежих кук при параллельных запросах API и загрузчика файлов.
 */
internal object SpbCookieRotator {
    private val mutex = Mutex()

    suspend fun persist(
        sessionStorage: SessionStorage,
        requested: SessionCredentials,
        setCookieHeaders: List<String>,
    ): Boolean {
        if (setCookieHeaders.isEmpty()) return false
        return mutex.withLock {
            val current = sessionStorage.getSession() ?: return@withLock false
            if (current.isDemoMode || current.copy(selectedStudentId = requested.selectedStudentId) != requested) return@withLock false

            val updates = mutableMapOf<String, String>()
            for (rawHeader in setCookieHeaders) {
                val pair = rawHeader.substringBefore(";").trim()
                val eqIdx = pair.indexOf('=')
                if (eqIdx <= 0) continue
                val name = pair.substring(0, eqIdx).trim()
                val value = pair.substring(eqIdx + 1).trim().trim('"')
                if (name.isEmpty() || value.isEmpty()) continue
                val lower = value.lowercase()
                if (lower == "deleted" || lower == "null" || lower == "none") continue
                if (current.cookies[name] != value) {
                    updates[name] = value
                }
            }
            if (updates.isEmpty()) return@withLock false

            sessionStorage.compareAndSet(
                current,
                current.copy(
                    cookies = current.cookies + updates,
                    updatedAtEpochMillis = System.currentTimeMillis(),
                ),
            )
        }
    }
}
