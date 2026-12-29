package ru.granit.diary.di

import ru.granit.diary.core.model.contract.DiaryRemoteSource
import ru.granit.diary.core.model.contract.PortalAuthKind
import ru.granit.diary.core.model.contract.PortalCapabilities
import ru.granit.diary.core.model.contract.PortalDescriptor
import ru.granit.diary.core.model.contract.PortalIds
import ru.granit.diary.core.model.contract.PortalProvider
import ru.granit.diary.provider.spb.mock.FakeSpbRemoteSource

object DemoSourceProvider {
    val isAvailable: Boolean = true

    fun createProvider(): PortalProvider? = object : PortalProvider {
        override val descriptor = PortalDescriptor(
            id = PortalIds.DEMO,
            displayName = "Демо-режим",
            shortName = "Демо",
            description = "Локальные тестовые данные без входа в портал",
            authKind = PortalAuthKind.DEMO,
            capabilities = PortalCapabilities(
                supportsTeachers = true,
                supportsFinalGrades = true,
                supportsAttachments = false,
                supportsSilentRefresh = false,
                supportsSessionCheck = false,
            ),
        )
        override val remoteSource: DiaryRemoteSource = FakeSpbRemoteSource()
    }
}
