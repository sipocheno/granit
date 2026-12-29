package ru.granit.diary.core.model.contract

/**
 * Идентификаторы встроенных и будущих сторонних провайдеров электронных дневников.
 */
object PortalIds {
    const val SPB = "spb"
    const val DEMO = "demo"
}

enum class PortalAuthKind {
    WEB_VIEW_COOKIES,
    CREDENTIALS,
    TOKEN,
    DEMO,
}

data class PortalCapabilities(
    val supportsTeachers: Boolean = true,
    val supportsFinalGrades: Boolean = true,
    val supportsAttachments: Boolean = true,
    val supportsSilentRefresh: Boolean = true,
    val supportsSessionCheck: Boolean = true,
)

data class PortalDescriptor(
    val id: String,
    val displayName: String,
    val shortName: String,
    val description: String,
    val authKind: PortalAuthKind,
    val baseUrl: String? = null,
    val authButtonLabel: String? = null,
    val sessionExpiredHint: String? = null,
    val capabilities: PortalCapabilities = PortalCapabilities(),
)

/**
 * Параметры WebView-авторизации, поставляемые провайдером портала.
 * Позволяет `AuthScreen` и `SilentPortalRefresher` работать без хардкода URL/кук конкретного региона.
 */
data class PortalAuthConfig(
    val baseUrl: String,
    val loginUrl: String,
    val defaultUserAgent: String,
    val authFlowMarkers: Set<String> = emptySet(),
    val appSectionMarkers: Set<String> = emptySet(),
    val authCookieMarkers: Set<String> = emptySet(),
    val interactiveRedirectHosts: Set<String> = emptySet(),
)

data class DownloadedFile(
    val fileName: String,
    val contentType: String?,
    val bytes: ByteArray,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DownloadedFile) return false
        return fileName == other.fileName &&
            contentType == other.contentType &&
            bytes.contentEquals(other.bytes)
    }

    override fun hashCode(): Int {
        var result = fileName.hashCode()
        result = 31 * result + (contentType?.hashCode() ?: 0)
        result = 31 * result + bytes.contentHashCode()
        return result
    }
}

interface PortalAttachmentDownloader {
    suspend fun download(url: String, fallbackName: String): DiaryResult<DownloadedFile>
}

/**
 * Единая точка подключения портала (источник данных, загрузчик файлов, конфиг авторизации).
 * Для добавления нового портала (например, МЭШ или Дневник.ру) достаточно реализовать
 * этот интерфейс в отдельном модуле `:provider:<id>` и зарегистрировать его в Koin.
 */
interface PortalProvider {
    val descriptor: PortalDescriptor
    val remoteSource: DiaryRemoteSource
    val authConfig: PortalAuthConfig? get() = null
    val attachmentDownloader: PortalAttachmentDownloader? get() = null
}

/**
 * Реестр подключённых порталов.
 */
class PortalRegistry(
    providers: List<PortalProvider>,
    val defaultPortalId: String = PortalIds.SPB,
) {
    private val map: LinkedHashMap<String, PortalProvider> = LinkedHashMap<String, PortalProvider>().apply {
        providers.forEach { put(it.descriptor.id, it) }
    }

    fun all(): List<PortalProvider> = map.values.toList()

    fun interactive(): List<PortalProvider> =
        map.values.filter { it.descriptor.authKind != PortalAuthKind.DEMO }

    fun get(id: String?): PortalProvider? = id?.let { map[it] }

    fun getOrDefault(id: String?): PortalProvider =
        get(id) ?: map[defaultPortalId] ?: map.values.first()
}
