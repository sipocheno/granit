package ru.granit.diary.provider.spb

import ru.granit.diary.core.model.contract.DiaryRemoteSource
import ru.granit.diary.core.model.contract.PortalAttachmentDownloader
import ru.granit.diary.core.model.contract.PortalAuthConfig
import ru.granit.diary.core.model.contract.PortalAuthKind
import ru.granit.diary.core.model.contract.PortalCapabilities
import ru.granit.diary.core.model.contract.PortalDescriptor
import ru.granit.diary.core.model.contract.PortalIds
import ru.granit.diary.core.model.contract.PortalProvider
import ru.granit.diary.core.model.contract.SessionStorage
import ru.granit.diary.core.model.contract.SessionCredentials
import ru.granit.diary.provider.spb.api.SpbApiClient
import ru.granit.diary.provider.spb.api.SpbFileDownloader
import ru.granit.diary.provider.spb.session.SpbSessionConfig

/**
 * Ключи специфичных полей `Student.extras` для портала Санкт-Петербурга.
 */
object SpbExtraKeys {
    const val EDUCATION_ID = "education_id"
    const val GROUP_ID = "group_id"
}

/**
 * Провайдер портала электронных дневников Санкт-Петербурга (`dnevnik2.petersburgedu.ru`).
 */
class SpbPortalProvider(
    sessionStorage: SessionStorage,
) : PortalProvider {

    override val descriptor: PortalDescriptor = PortalDescriptor(
        id = PortalIds.SPB,
        displayName = "Петербургское образование",
        shortName = "Дневник СПб",
        description = "dnevnik2.petersburgedu.ru (вход через Госуслуги)",
        authKind = PortalAuthKind.WEB_VIEW_COOKIES,
        baseUrl = SpbSessionConfig.BASE_URL,
        authButtonLabel = "Войти через ЕСИА (Госуслуги)",
        sessionExpiredHint = "Сессия ЕСИА истекла",
        capabilities = PortalCapabilities(
            supportsTeachers = true,
            supportsFinalGrades = true,
            supportsAttachments = true,
            supportsSilentRefresh = true,
            supportsSessionCheck = true,
        ),
    )

    private val apiClient = SpbApiClient(sessionStorage)
    override val remoteSource: DiaryRemoteSource = apiClient

    fun clearDirectoryCache() = apiClient.clearDirectoryCache()

    override suspend fun validateSession(candidate: SessionCredentials) = apiClient.validateSession(candidate)

    override val attachmentDownloader: PortalAttachmentDownloader = SpbFileDownloader(sessionStorage)

    override val authConfig: PortalAuthConfig = PortalAuthConfig(
        baseUrl = SpbSessionConfig.BASE_URL,
        loginUrl = SpbSessionConfig.LOGIN_URL,
        defaultUserAgent = SpbSessionConfig.DEFAULT_USER_AGENT,
        authFlowMarkers = setOf("/login", "/auth", "/esia", "/callback", "esia.gosuslugi.ru"),
        appSectionMarkers = setOf("/estimate", "/journal", "/diary", "/profile"),
        authCookieMarkers = setOf("x-jwt-token", "sso-key", "jwt"),
        interactiveRedirectHosts = setOf("esia.gosuslugi.ru"),
    )
}
