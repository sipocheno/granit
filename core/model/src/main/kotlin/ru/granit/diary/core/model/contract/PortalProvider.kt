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
) {
    fun isPortalUrl(url: String): Boolean = runCatching {
        val origin = java.net.URI(baseUrl)
        val target = java.net.URI(url)
        target.scheme.equals("https", true) && target.host != null && target.host.equals(origin.host, true) &&
            target.userInfo == null && (if (target.port == -1) 443 else target.port) ==
            (if (origin.port == -1) 443 else origin.port)
    }.getOrDefault(false)
}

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

data class ValidatedSession(val session: SessionCredentials, val students: List<ru.granit.diary.core.model.entity.Student>)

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

    /** Проверяет новый вход изолированно от действующей сессии. */
    suspend fun validateSession(candidate: SessionCredentials): DiaryResult<ValidatedSession> =
        DiaryResult.Failure(DiaryError.SessionExpired)
}

/**
 * Реестр подключённых порталов.
 */
class PortalRegistry(
    providers: List<PortalProvider>,
    val defaultPortalId: String = PortalIds.SPB,
) {
    private val map: LinkedHashMap<String, PortalProvider> = LinkedHashMap<String, PortalProvider>().apply {
        require(providers.isNotEmpty()) { "Нет зарегистрированных порталов" }
        providers.forEach {
            require(put(it.descriptor.id, it) == null) { "Повторный идентификатор портала" }
        }
    }

    fun all(): List<PortalProvider> = map.values.toList()

    fun interactive(): List<PortalProvider> =
        map.values.filter { it.descriptor.authKind != PortalAuthKind.DEMO }

    fun get(id: String?): PortalProvider? = id?.let { map[it] }

    fun getOrDefault(id: String?): PortalProvider =
        get(id) ?: map[defaultPortalId] ?: map.values.first()
}
