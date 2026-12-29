package ru.granit.diary.data

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import ru.granit.diary.core.model.contract.PortalIds
import ru.granit.diary.core.model.contract.SessionCredentials

@Serializable
private data class ExportableSession(
    val providerId: String = PortalIds.SPB,
    val cookies: Map<String, String> = emptyMap(),
    val userAgent: String = "",
    val selectedStudentId: String? = null,
    val updatedAtEpochMillis: Long = 0L,
    val extras: Map<String, String> = emptyMap(),
)

@Serializable
private data class EncryptedEnvelope(
    val version: Int = 1,
    val saltB64: String,
    val ivB64: String,
    val cipherB64: String,
)

/**
 * Шифрует и расшифровывает сессию портала паролем пользователя (PBKDF2 + AES-256-GCM).
 * Позволяет перенести вход в Госуслуги при полной переустановке приложения
 * без ослабления защиты `allowBackup="false"` и без облачного хранения кук.
 */
object SessionBackupCrypto {
    private const val ITERATIONS = 210_000
    private const val KEY_LENGTH_BITS = 256
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val TAG_LENGTH_BITS = 128

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encrypt(session: SessionCredentials, password: String): String {
        require(password.length >= 4) { "Пароль должен содержать минимум 4 символа" }
        val salt = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { SecureRandom().nextBytes(it) }
        val key = deriveKey(password, salt)
        val payload = ExportableSession(
            providerId = session.resolvedProviderId,
            cookies = session.cookies,
            userAgent = session.userAgent,
            selectedStudentId = session.selectedStudentId,
            updatedAtEpochMillis = session.updatedAtEpochMillis,
            extras = session.extras,
        )
        val plain = json.encodeToString(payload).toByteArray(Charsets.UTF_8)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_LENGTH_BITS, iv))
        val encrypted = cipher.doFinal(plain)
        val encoder = Base64.getEncoder()
        return json.encodeToString(
            EncryptedEnvelope(
                saltB64 = encoder.encodeToString(salt),
                ivB64 = encoder.encodeToString(iv),
                cipherB64 = encoder.encodeToString(encrypted),
            ),
        )
    }

    fun decrypt(rawEnvelope: String, password: String): Result<SessionCredentials> = runCatching {
        val envelope = json.decodeFromString<EncryptedEnvelope>(rawEnvelope)
        val decoder = Base64.getDecoder()
        val salt = decoder.decode(envelope.saltB64)
        val iv = decoder.decode(envelope.ivB64)
        val cipherBytes = decoder.decode(envelope.cipherB64)
        val key = deriveKey(password, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_LENGTH_BITS, iv))
        val plain = cipher.doFinal(cipherBytes)
        val payload = json.decodeFromString<ExportableSession>(plain.toString(Charsets.UTF_8))
        SessionCredentials(
            providerId = payload.providerId,
            cookies = payload.cookies,
            userAgent = payload.userAgent,
            selectedStudentId = payload.selectedStudentId,
            isDemoMode = payload.providerId == PortalIds.DEMO,
            updatedAtEpochMillis = payload.updatedAtEpochMillis,
            extras = payload.extras,
        )
    }

    private fun deriveKey(password: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, ITERATIONS, KEY_LENGTH_BITS)
        return try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            val bytes = factory.generateSecret(spec).encoded
            SecretKeySpec(bytes, "AES")
        } finally {
            spec.clearPassword()
        }
    }
}
