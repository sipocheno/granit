package ru.granit.diary.core.storage.security

import android.content.Context
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager

/**
 * Менеджер шифрования на базе Google Tink + Android Keystore.
 * Заменяет устаревший EncryptedSharedPreferences.
 */
class CryptoManager(context: Context) {

    private val aead: Aead by lazy {
        AeadConfig.register()
        val keysetHandle = AndroidKeysetManager.Builder()
            .withSharedPref(context.applicationContext, KEYSET_NAME, PREF_FILE_NAME)
            .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
            .withMasterKeyUri(MASTER_KEY_URI)
            .build()
            .keysetHandle
        keysetHandle.getPrimitive(RegistryConfiguration.get(), Aead::class.java)
    }

    fun encrypt(plainText: ByteArray, associatedData: ByteArray = ASSOCIATED_DATA): ByteArray =
        aead.encrypt(plainText, associatedData)

    fun decrypt(cipherText: ByteArray, associatedData: ByteArray = ASSOCIATED_DATA): ByteArray =
        aead.decrypt(cipherText, associatedData)

    companion object {
        private const val KEYSET_NAME = "granit_session_keyset"
        private const val PREF_FILE_NAME = "granit_tink_keyset_prefs"
        private const val MASTER_KEY_URI = "android-keystore://granit_session_master_key"
        private val ASSOCIATED_DATA = "ru.granit.diary.session.v1".toByteArray(Charsets.UTF_8)
    }
}
