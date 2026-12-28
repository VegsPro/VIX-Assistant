package com.vegspro.vixassistant.core.models

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Stores provider settings locally and encrypts API credentials with Android Keystore. */
class ModelConfigStore(context: Context) {
    private val preferences = context.getSharedPreferences("vix_model_settings", Context.MODE_PRIVATE)

    fun save(configuration: ModelConfiguration) {
        preferences.edit()
            .putString("provider", configuration.provider.name)
            .putString("model", configuration.model)
            .putString("base_url", configuration.baseUrl)
            .putString("api_key", encrypt(configuration.apiKey))
            .putString("temperature", configuration.temperature.toString())
            .putInt("max_tokens", configuration.maxOutputTokens)
            .apply()
    }

    fun load(): ModelConfiguration? {
        val provider = preferences.getString("provider", null)?.let {
            runCatching { ModelProvider.valueOf(it) }.getOrNull()
        } ?: return null
        val model = preferences.getString("model", null) ?: return null
        val key = preferences.getString("api_key", null)?.let { runCatching { decrypt(it) }.getOrNull() } ?: ""
        return runCatching {
            ModelConfiguration(
                provider = provider,
                model = model,
                baseUrl = preferences.getString("base_url", provider.defaultBaseUrl) ?: provider.defaultBaseUrl,
                apiKey = key,
                temperature = preferences.getString("temperature", "0.4")?.toDoubleOrNull() ?: 0.4,
                maxOutputTokens = preferences.getInt("max_tokens", 2048)
            )
        }.getOrNull()
    }

    fun clear() { preferences.edit().clear().apply() }

    private fun encrypt(value: String): String {
        if (value.isEmpty()) return ""
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(cipher.iv + encrypted, Base64.NO_WRAP)
    }

    private fun decrypt(value: String): String {
        if (value.isEmpty()) return ""
        val packed = Base64.decode(value, Base64.NO_WRAP)
        require(packed.size > IV_LENGTH)
        val iv = packed.copyOfRange(0, IV_LENGTH)
        val encrypted = packed.copyOfRange(IV_LENGTH, packed.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
        return cipher.doFinal(encrypted).toString(Charsets.UTF_8)
    }

    private fun secretKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    companion object {
        private const val KEY_ALIAS = "vix_assistant_model_api_key"
        private const val IV_LENGTH = 12
    }
}
