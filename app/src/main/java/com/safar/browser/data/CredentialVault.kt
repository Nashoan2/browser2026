package com.safar.browser.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class CredentialVault(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(VAULT_PREFS_NAME, Context.MODE_PRIVATE)

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun loadCredentials(): List<SavedCredential> {
        val raw = decryptString(prefs.getString(KEY_ENCRYPTED_CREDENTIALS, null)) ?: return emptyList()
        return runCatching {
            json.decodeFromString<List<SavedCredential>>(raw)
        }.getOrDefault(emptyList())
    }

    fun saveCredentials(credentials: List<SavedCredential>) {
        val encoded = json.encodeToString(credentials)
        val encrypted = encryptString(encoded) ?: return
        prefs.edit().putString(KEY_ENCRYPTED_CREDENTIALS, encrypted).apply()
    }

    fun loadPersonalProfile(): PersonalProfile {
        val raw = decryptString(prefs.getString(KEY_ENCRYPTED_PROFILE, null)) ?: return PersonalProfile()
        return runCatching {
            json.decodeFromString<PersonalProfile>(raw)
        }.getOrDefault(PersonalProfile())
    }

    fun savePersonalProfile(profile: PersonalProfile) {
        val encoded = json.encodeToString(profile)
        val encrypted = encryptString(encoded) ?: return
        prefs.edit().putString(KEY_ENCRYPTED_PROFILE, encrypted).apply()
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun encryptString(plaintext: String): String? = runCatching {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
        val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
        val dataB64 = Base64.encodeToString(ciphertext, Base64.NO_WRAP)
        "$ivB64:$dataB64"
    }.getOrNull()

    private fun decryptString(payload: String?): String? {
        if (payload.isNullOrBlank()) return null
        val parts = payload.split(":", limit = 2)
        if (parts.size != 2) return null
        return runCatching {
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val ciphertext = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            val spec = GCMParameterSpec(GCM_TAG_BITS, iv)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), spec)
            String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)
        }.getOrNull()
    }

    companion object {
        private const val VAULT_PREFS_NAME = "safar_secure_vault"
        private const val KEY_ENCRYPTED_CREDENTIALS = "enc_credentials_v1"
        private const val KEY_ENCRYPTED_PROFILE = "enc_profile_v1"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "safar_credential_vault_key_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
    }
}
