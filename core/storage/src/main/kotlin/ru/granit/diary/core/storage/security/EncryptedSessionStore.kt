package ru.granit.diary.core.storage.security

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import androidx.datastore.dataStoreFile
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import ru.granit.diary.core.model.contract.SessionCredentials
import ru.granit.diary.core.model.contract.SessionStorage

@Serializable
data class StoredSessionPayload(
    val cookies: Map<String, String> = emptyMap(),
    val userAgent: String = "",
    val selectedStudentId: String? = null,
    val isDemoMode: Boolean = false,
    val updatedAtEpochMillis: Long = 0L,
)

private val sessionJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

private class EncryptedSessionSerializer(
    private val cryptoManager: CryptoManager,
) : Serializer<StoredSessionPayload?> {

    override val defaultValue: StoredSessionPayload? = null

    override suspend fun readFrom(input: InputStream): StoredSessionPayload? {
        val bytes = input.readBytes()
        if (bytes.isEmpty()) return null
        return runCatching {
            val decrypted = cryptoManager.decrypt(bytes)
            sessionJson.decodeFromString<StoredSessionPayload>(decrypted.toString(Charsets.UTF_8))
        }.getOrNull()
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

    private val dataStore: DataStore<StoredSessionPayload?> = DataStoreFactory.create(
        serializer = EncryptedSessionSerializer(cryptoManager),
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

    override suspend fun updateSelectedStudent(studentId: String) {
        dataStore.updateData { current ->
            current?.copy(selectedStudentId = studentId)
        }
    }

    override suspend fun clearSession() {
        dataStore.updateData { null }
    }

    private fun StoredSessionPayload.toDomain() = SessionCredentials(
        cookies = cookies,
        userAgent = userAgent,
        selectedStudentId = selectedStudentId,
        isDemoMode = isDemoMode,
        updatedAtEpochMillis = updatedAtEpochMillis,
    )

    private fun SessionCredentials.toPayload() = StoredSessionPayload(
        cookies = cookies,
        userAgent = userAgent,
        selectedStudentId = selectedStudentId,
        isDemoMode = isDemoMode,
        updatedAtEpochMillis = updatedAtEpochMillis,
    )

    companion object {
        private const val SESSION_FILE_NAME = "granit_session.enc"
    }
}
