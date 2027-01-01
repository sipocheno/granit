package ru.granit.diary.provider.contract

import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import ru.granit.diary.core.model.contract.PortalAuthKind
import ru.granit.diary.core.model.contract.PortalProvider
import ru.granit.diary.core.model.contract.PortalRegistry
import ru.granit.diary.core.model.contract.SessionCredentials
import ru.granit.diary.core.model.contract.SessionStorage

/**
 * In-memory реализация [SessionStorage] для контрактных тестов любого провайдера портала.
 */
class InMemorySessionStorage : SessionStorage {
    private val flow = MutableStateFlow<SessionCredentials?>(null)
    override val sessionFlow: Flow<SessionCredentials?> = flow
    override suspend fun getSession(): SessionCredentials? = flow.value
    override suspend fun saveSession(session: SessionCredentials) { flow.value = session }
    override suspend fun compareAndSet(expected: SessionCredentials?, replacement: SessionCredentials?): Boolean =
        flow.compareAndSet(expected, replacement)

    override suspend fun updateSelectedStudent(studentId: String) {
        flow.value = flow.value?.copy(selectedStudentId = studentId)
    }
    override suspend fun clearSession() { flow.value = null }
}

/**
 * Универсальный набор контрактных проверок для любого [PortalProvider].
 * Подключите `testImplementation(project(":provider:contract-test"))` в модуле `:provider:<id>`.
 */
object PortalProviderContractChecks {
    fun assertSatisfiesContract(provider: PortalProvider) {
        val desc = provider.descriptor
        assertTrue(desc.id.isNotBlank(), "PortalDescriptor.id не должен быть пустым")
        assertTrue(desc.displayName.isNotBlank(), "PortalDescriptor.displayName не должен быть пустым")
        assertTrue(desc.shortName.isNotBlank(), "PortalDescriptor.shortName не должен быть пустым")

        if (desc.authKind == PortalAuthKind.WEB_VIEW_COOKIES) {
            val auth = assertNotNull(provider.authConfig, "Для WEB_VIEW_COOKIES нужен authConfig")
            assertTrue(auth.baseUrl.startsWith("https://"), "baseUrl должен использовать HTTPS")
            assertTrue(auth.loginUrl.startsWith("https://"), "loginUrl должен использовать HTTPS")
            assertTrue(auth.defaultUserAgent.isNotBlank(), "defaultUserAgent не должен быть пустым")
            assertTrue(auth.authCookieMarkers.isNotEmpty(), "authCookieMarkers не должен быть пустым")
        }

        if (desc.capabilities.supportsAttachments) {
            assertNotNull(provider.attachmentDownloader, "supportsAttachments=true требует attachmentDownloader")
        }

        val registry = PortalRegistry(listOf(provider), defaultPortalId = desc.id)
        assertEquals(provider, registry.getOrDefault(null))
        assertEquals(provider, registry.getOrDefault("unknown"))
        if (desc.authKind != PortalAuthKind.DEMO) {
            assertEquals(1, registry.interactive().size)
        }
    }
}
