package ru.granit.diary.di

import ru.granit.diary.core.model.contract.PortalProvider

object DemoSourceProvider {
    val isAvailable: Boolean = false
    fun createProvider(): PortalProvider? = null
}
