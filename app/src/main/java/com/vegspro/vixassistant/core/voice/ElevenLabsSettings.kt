package com.vegspro.vixassistant.core.voice

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class ElevenLabsSettings(
    val enabled: Boolean = false,
    val apiKey: String = "",
    val voiceId: String = "ru-RU-DmitryNeural",
    val provider: String = "android",
    val baseUrl: String = "https://tts.mishubaobao.com/v1",
    val model: String = "tts-1",
    val folderId: String = ""
)

class ElevenLabsSettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("vix_elevenlabs", Context.MODE_PRIVATE)
    fun load() = ElevenLabsSettings(
        enabled = prefs.getBoolean("enabled", false),
        apiKey = prefs.getString("api_key", null)?.let { runCatching { decrypt(it) }.getOrNull() }.orEmpty(),
        voiceId = prefs.getString("voice_id", "ru-RU-DmitryNeural") ?: "ru-RU-DmitryNeural",
        provider = prefs.getString("provider", "android") ?: "android",
        baseUrl = prefs.getString("base_url", "https://tts.mishubaobao.com/v1") ?: "https://tts.mishubaobao.com/v1",
        model = prefs.getString("model", "tts-1") ?: "tts-1",
        folderId = prefs.getString("folder_id", "") ?: ""
    )
    fun save(value: ElevenLabsSettings) {
        prefs.edit().putBoolean("enabled", value.enabled).putString("api_key", encrypt(value.apiKey.trim())).putString("voice_id", value.voiceId.trim()).putString("provider", value.provider).putString("base_url", value.baseUrl.trim()).putString("model", value.model.trim()).putString("folder_id", value.folderId.trim()).apply()
    }
    private fun encrypt(value: String): String {
        if (value.isEmpty()) return ""
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        return Base64.encodeToString(cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
    }
    private fun decrypt(value: String): String {
        if (value.isEmpty()) return ""
        val packed = Base64.decode(value, Base64.NO_WRAP)
        require(packed.size > 12)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, packed.copyOfRange(0, 12)))
        return cipher.doFinal(packed.copyOfRange(12, packed.size)).toString(Charsets.UTF_8)
    }
    private fun secretKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true).build())
        return generator.generateKey()
    }
    companion object { private const val KEY_ALIAS = "vix_elevenlabs_api_key" }
}
