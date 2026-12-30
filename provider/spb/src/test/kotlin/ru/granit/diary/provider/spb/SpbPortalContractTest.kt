package ru.granit.diary.provider.spb

import kotlin.test.assertEquals
import org.junit.jupiter.api.Test
import ru.granit.diary.core.model.contract.PortalAuthKind
import ru.granit.diary.core.model.contract.PortalIds
import ru.granit.diary.provider.contract.InMemorySessionStorage
import ru.granit.diary.provider.contract.PortalProviderContractChecks

class SpbPortalContractTest {

    @Test
    fun spbProviderSatisfiesPortalContract() {
        val provider = SpbPortalProvider(InMemorySessionStorage())
        PortalProviderContractChecks.assertSatisfiesContract(provider)
        assertEquals(PortalIds.SPB, provider.descriptor.id)
        assertEquals(PortalAuthKind.WEB_VIEW_COOKIES, provider.descriptor.authKind)
    }
}
