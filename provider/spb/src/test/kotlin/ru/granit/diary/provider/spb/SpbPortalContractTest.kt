package ru.granit.diary.provider.spb

import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test
import ru.granit.diary.core.model.contract.PortalAuthKind
import ru.granit.diary.core.model.contract.PortalIds
import ru.granit.diary.core.model.contract.PortalRegistry
import ru.granit.diary.core.model.contract.SessionCredentials
import ru.granit.diary.core.model.contract.SessionStorage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

class SpbPortalContractTest {

    private class FakeSessionStorage : SessionStorage {
        private val flow = MutableStateFlow<SessionCredentials?>(null)
        override val sessionFlow: Flow<SessionCredentials?> = flow
        override suspend fun getSession(): SessionCredentials? = flow.value
        override suspend fun saveSession(session: SessionCredentials) { flow.value = session }
        override suspend fun updateSelectedStudent(studentId: String) {
            flow.value = flow.value?.copy(selectedStudentId = studentId)
        }
        override suspend fun clearSession() { flow.value = null }
    }

    @Test
    fun spbProviderSatisfiesPortalContract() {
        val provider = SpbPortalProvider(FakeSessionStorage())
        val desc = provider.descriptor
        assertEquals(PortalIds.SPB, desc.id)
        assertTrue(desc.displayName.isNotBlank())
        assertTrue(desc.shortName.isNotBlank())
        assertEquals(PortalAuthKind.WEB_VIEW_COOKIES, desc.authKind)

        val auth = assertNotNull(provider.authConfig)
        assertTrue(auth.baseUrl.startsWith("https://"))
        assertTrue(auth.loginUrl.startsWith("https://"))
        assertTrue(auth.defaultUserAgent.isNotBlank())
        assertTrue(auth.authCookieMarkers.isNotEmpty())

        assertNotNull(provider.attachmentDownloader)

        val registry = PortalRegistry(listOf(provider), defaultPortalId = PortalIds.SPB)
        assertEquals(provider, registry.getOrDefault(null))
        assertEquals(provider, registry.getOrDefault("unknown"))
        assertEquals(1, registry.interactive().size)
    }
}
