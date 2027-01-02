package ru.granit.diary.core.storage.security

import android.content.Context
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Менеджер шифрования на базе Google Tink + Android Keystore.
 * Заменяет устаревший EncryptedSharedPreferences.
 */
class CryptoManager(context: Context) {

    private val appContext = context.applicationContext
    private val lock = Any()
    private val keyInvalidated = AtomicBoolean(false)

    @Volatile
    private var cachedAead: Aead? = null

    internal fun consumeKeyInvalidatedFlag(): Boolean = keyInvalidated.getAndSet(false)

    private fun getOrCreateAead(): Aead {
        cachedAead?.let { return it }
        return synchronized(lock) {
            cachedAead?.let { return it }
            initializeAead().also { cachedAead = it }
        }
    }

    private fun initializeAead(): Aead {
        AeadConfig.register()
        return try {
            buildAead()
        } catch (_: GeneralSecurityException) {
            recoverAead()
        } catch (_: IOException) {
            recoverAead()
        }
    }

    private fun recoverAead(): Aead {
        clearKeysetAndMasterKey()
        keyInvalidated.set(true)
        return buildAead()
    }

    private fun buildAead(): Aead {
        val keysetHandle = AndroidKeysetManager.Builder()
            .withSharedPref(appContext, KEYSET_NAME, PREF_FILE_NAME)
            .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
            .withMasterKeyUri(MASTER_KEY_URI)
            .build()
            .keysetHandle
        return keysetHandle.getPrimitive(RegistryConfiguration.get(), Aead::class.java)
    }

    private fun clearKeysetAndMasterKey() {
        appContext.getSharedPreferences(PREF_FILE_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        try {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (keyStore.containsAlias(MASTER_KEY_ALIAS)) {
                keyStore.deleteEntry(MASTER_KEY_ALIAS)
            }
        } catch (_: GeneralSecurityException) {
            // Если alias уже недоступен или повреждён, продолжаем попытку пересоздать keyset.
        } catch (_: IOException) {
            // Ошибка доступа к Keystore при удалении старого alias не должна блокировать восстановление.
        }
    }

    fun encrypt(plainText: ByteArray, associatedData: ByteArray = ASSOCIATED_DATA): ByteArray =
        getOrCreateAead().encrypt(plainText, associatedData)

    fun decrypt(cipherText: ByteArray, associatedData: ByteArray = ASSOCIATED_DATA): ByteArray =
        getOrCreateAead().decrypt(cipherText, associatedData)

    companion object {
        private const val KEYSET_NAME = "granit_session_keyset"
        private const val PREF_FILE_NAME = "granit_tink_keyset_prefs"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val MASTER_KEY_ALIAS = "granit_session_master_key"
        private const val MASTER_KEY_URI = "android-keystore://$MASTER_KEY_ALIAS"
        private val ASSOCIATED_DATA = "ru.granit.diary.session.v1".toByteArray(Charsets.UTF_8)
    }
}
