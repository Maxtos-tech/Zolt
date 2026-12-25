package com.maxtos.zolt

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class SecureStore(context: Context) {
    private val preferences = context.getSharedPreferences("zolt_settings", Context.MODE_PRIVATE)
    private val alias = "zolt_api_key_v1"

    fun saveApiKey(value: String) {
        if (value.isBlank()) {
            preferences.edit().remove("api_iv").remove("api_ciphertext").apply()
            return
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        preferences.edit()
            .putString("api_iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .putString("api_ciphertext", Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .apply()
    }

    fun readApiKey(): String {
        val ivText = preferences.getString("api_iv", null) ?: return ""
        val dataText = preferences.getString("api_ciphertext", null) ?: return ""
        return runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                getOrCreateKey(),
                GCMParameterSpec(128, Base64.decode(ivText, Base64.NO_WRAP))
            )
            String(cipher.doFinal(Base64.decode(dataText, Base64.NO_WRAP)), Charsets.UTF_8)
        }.getOrDefault("")
    }

    /** Stores a user's own GitHub token encrypted with a separate Android Keystore key. */
    fun saveGitHubToken(value: String) {
        val ivKey = "github_iv"
        val dataKey = "github_ciphertext"
        if (value.isBlank()) {
            preferences.edit().remove(ivKey).remove(dataKey).apply()
            return
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey("zolt_github_token_v1"))
        val encrypted = cipher.doFinal(value.trim().toByteArray(Charsets.UTF_8))
        preferences.edit()
            .putString(ivKey, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .putString(dataKey, Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .apply()
    }

    fun readGitHubToken(): String {
        val ivText = preferences.getString("github_iv", null) ?: return ""
        val dataText = preferences.getString("github_ciphertext", null) ?: return ""
        return runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey("zolt_github_token_v1"),
                GCMParameterSpec(128, Base64.decode(ivText, Base64.NO_WRAP)))
            String(cipher.doFinal(Base64.decode(dataText, Base64.NO_WRAP)), Charsets.UTF_8)
        }.getOrDefault("")
    }

    fun saveConfig(endpoint: String, model: String) {
        preferences.edit().putString("endpoint", endpoint).putString("model", model).apply()
    }

    fun endpoint(): String = preferences.getString(
        "endpoint", "https://api.openai.com/v1/chat/completions"
    ) ?: "https://api.openai.com/v1/chat/completions"

    fun model(): String = preferences.getString("model", "gpt-4o-mini") ?: "gpt-4o-mini"

    private fun getOrCreateKey(keyAlias: String = alias): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(keyAlias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                keyAlias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }
}
