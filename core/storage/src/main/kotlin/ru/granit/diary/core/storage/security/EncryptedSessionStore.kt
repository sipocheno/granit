package ru.granit.diary.core.storage.security

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import androidx.datastore.dataStoreFile
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.GeneralSecurityException
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import ru.granit.diary.core.model.contract.PortalIds
import ru.granit.diary.core.model.contract.SessionCredentials
import ru.granit.diary.core.model.contract.SessionStorage

@Serializable
data class StoredSessionPayload(
    val providerId: String = PortalIds.SPB,
    val cookies: Map<String, String> = emptyMap(),
    val userAgent: String = "",
    val selectedStudentId: String? = null,
    val isDemoMode: Boolean = false,
    val updatedAtEpochMillis: Long = 0L,
    val extras: Map<String, String> = emptyMap(),
)

private val sessionJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

private class EncryptedSessionSerializer(
    private val cryptoManager: CryptoManager,
    private val onKeyInvalidated: () -> Unit,
) : Serializer<StoredSessionPayload?> {

    override val defaultValue: StoredSessionPayload? = null

    override suspend fun readFrom(input: InputStream): StoredSessionPayload? {
        val bytes = input.readBytes()
        if (bytes.isEmpty()) return null
        val decrypted = try {
            cryptoManager.decrypt(bytes)
        } catch (e: CancellationException) {
            throw e
        } catch (_: GeneralSecurityException) {
            if (cryptoManager.consumeKeyInvalidatedFlag()) {
                onKeyInvalidated()
            }
            return null
        } catch (_: IOException) {
            if (cryptoManager.consumeKeyInvalidatedFlag()) {
                onKeyInvalidated()
            }
            return null
        } catch (_: Exception) {
            return null
        }
        return try {
            sessionJson.decodeFromString<StoredSessionPayload>(decrypted.toString(Charsets.UTF_8))
        } catch (_: IllegalArgumentException) {
            // Включая SerializationException: повреждение JSON не означает сброс ключа.
            null
        }
    }

    override suspend fun writeTo(t: StoredSessionPayload?, output: OutputStream) {
        if (t == null) {
            output.write(ByteArray(0))
            return
        }
        val plainBytes = sessionJson.encodeToString(t).toByteArray(Charsets.UTF_8)
        val encrypted = cryptoManager.encrypt(plainBytes)
        output.write(encrypted)
    }
}

/**
 * Зашифрованное хранилище сессии на базе DataStore + Google Tink (Android Keystore).
 */
class EncryptedSessionStore(
    context: Context,
    cryptoManager: CryptoManager,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) : SessionStorage {

    private val keyInvalidated = AtomicBoolean()

    fun consumeKeyInvalidatedFlag(): Boolean = keyInvalidated.getAndSet(false)

    private val dataStore: DataStore<StoredSessionPayload?> = DataStoreFactory.create(
        serializer = EncryptedSessionSerializer(
            cryptoManager = cryptoManager,
            onKeyInvalidated = { keyInvalidated.set(true) },
        ),
        scope = scope,
        produceFile = { context.applicationContext.dataStoreFile(SESSION_FILE_NAME) },
    )

    override val sessionFlow: Flow<SessionCredentials?> = dataStore.data.map { payload ->
        payload?.toDomain()
    }

    override suspend fun getSession(): SessionCredentials? = sessionFlow.firstOrNull()

    override suspend fun saveSession(session: SessionCredentials) {
        dataStore.updateData { session.toPayload() }
    }

    override suspend fun compareAndSet(expected: SessionCredentials?, replacement: SessionCredentials?): Boolean {
        var changed = false
        dataStore.updateData { current ->
            changed = current?.toDomain() == expected
            if (changed) replacement?.toPayload() else current
        }
        return changed
    }

    override suspend fun updateSelectedStudent(studentId: String) {
        dataStore.updateData { current ->
            current?.copy(selectedStudentId = studentId)
        }
    }

    override suspend fun clearSession() {
        dataStore.updateData { null }
    }

    private fun StoredSessionPayload.toDomain() = SessionCredentials(
        providerId = if (isDemoMode) PortalIds.DEMO else providerId.ifBlank { PortalIds.SPB },
        cookies = cookies,
        userAgent = userAgent,
        selectedStudentId = selectedStudentId,
        isDemoMode = isDemoMode || providerId == PortalIds.DEMO,
        updatedAtEpochMillis = updatedAtEpochMillis,
        extras = extras,
    )

    private fun SessionCredentials.toPayload() = StoredSessionPayload(
        providerId = resolvedProviderId,
        cookies = cookies,
        userAgent = userAgent,
        selectedStudentId = selectedStudentId,
        isDemoMode = isDemoMode,
        updatedAtEpochMillis = updatedAtEpochMillis,
        extras = extras,
    )

    companion object {
        private const val SESSION_FILE_NAME = "granit_session.enc"
    }
}
