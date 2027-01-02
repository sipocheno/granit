package ru.granit.diary.provider.spb.session

import java.util.UUID
import java.util.WeakHashMap
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ru.granit.diary.core.model.contract.SessionCredentials
import ru.granit.diary.core.model.contract.SessionStorage

/**
 * Потокобезопасное скользящее обновление Set-Cookie для портала СПб.
 * Мьютекс предотвращает потерю свежих кук при параллельных запросах API и загрузчика файлов.
 */
internal object SpbCookieRotator {
    private const val EXTRA_SESSION_ID = "spb_session_id"

    private class Lineage(
        val sessionId: String,
        val origin: SessionCredentials,
        val rotatedCookies: MutableSet<String> = mutableSetOf(),
    )

    private val mutex = Mutex()
    private val lineages = WeakHashMap<SessionStorage, Lineage>()

    fun assignSessionId(session: SessionCredentials): SessionCredentials =
        session.copy(extras = session.extras + (EXTRA_SESSION_ID to UUID.randomUUID().toString()))

    suspend fun persist(
        sessionStorage: SessionStorage,
        requested: SessionCredentials,
        setCookieHeaders: List<String>,
    ): Boolean {
        if (setCookieHeaders.isEmpty()) return false
        return mutex.withLock {
            val current = sessionStorage.getSession()
            if (current == null) {
                lineages.remove(sessionStorage)
                return@withLock false
            }
            if (current.isDemoMode) return@withLock false

            val currentSessionId = current.extras[EXTRA_SESSION_ID]
            val requestedSessionId = requested.extras[EXTRA_SESSION_ID]
            val existingLineage = lineages[sessionStorage]
            val activeLineage = existingLineage?.takeIf { it.sessionId == currentSessionId }
            if (existingLineage != null && activeLineage == null) {
                lineages.remove(sessionStorage)
            }

            val isSameStampedSession = currentSessionId != null &&
                requestedSessionId == currentSessionId &&
                current.resolvedProviderId == requested.resolvedProviderId &&
                current.userAgent == requested.userAgent
            val isLegacyFollowUp = currentSessionId != null &&
                requestedSessionId == null &&
                activeLineage != null &&
                activeLineage.origin.copy(selectedStudentId = requested.selectedStudentId) == requested
            val isExactMatch = currentSessionId == null &&
                current.copy(selectedStudentId = requested.selectedStudentId) == requested

            if (!isSameStampedSession && !isLegacyFollowUp && !isExactMatch) {
                return@withLock false
            }

            val blockedByLineage = if (isLegacyFollowUp) activeLineage.rotatedCookies else emptySet()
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
                if (name in blockedByLineage) continue
                if (current.cookies[name] != value) {
                    updates[name] = value
                }
            }
            if (updates.isEmpty()) return@withLock false

            val resolvedSessionId = currentSessionId ?: UUID.randomUUID().toString()
            val updatedExtras = if (currentSessionId == null) {
                current.extras + (EXTRA_SESSION_ID to resolvedSessionId)
            } else {
                current.extras
            }
            val saved = sessionStorage.compareAndSet(
                current,
                current.copy(
                    cookies = current.cookies + updates,
                    updatedAtEpochMillis = System.currentTimeMillis(),
                    extras = updatedExtras,
                ),
            )
            if (saved) {
                if (currentSessionId == null) {
                    lineages[sessionStorage] = Lineage(
                        sessionId = resolvedSessionId,
                        origin = current,
                        rotatedCookies = updates.keys.toMutableSet(),
                    )
                } else {
                    activeLineage?.rotatedCookies?.addAll(updates.keys)
                }
            }
            saved
        }
    }
}
