package com.example.data.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.ApiProvider
import com.example.data.model.KeySource
import com.example.data.remote.GoscoraBackendClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.TimeZone
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.goscoraDataStore: DataStore<Preferences> by preferencesDataStore(name = "goscora_secure_prefs")

/**
 * Stores administrator-entered credentials encrypted with a hardware-backed AES-256-GCM key
 * in AndroidKeyStore. No secret API keys are bundled in BuildConfig, resources, or app code.
 * Also stores a salted SHA-256 hash of the Administrator passcode for Settings -> Administrator.
 */
class SecureKeyStore(private val context: Context) {

    companion object {
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "goscora_api_key_master_aes"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128

        private val KEY_SPORTSTATS = stringPreferencesKey("enc_sportstatsapi_key")
        private val KEY_SPORTMONKS = stringPreferencesKey("enc_sportmonks_key")
        private val KEY_GROQ = stringPreferencesKey("enc_groq_key")

        private val KEY_ADMIN_SALT = stringPreferencesKey("admin_pin_salt")
        private val KEY_ADMIN_HASH = stringPreferencesKey("admin_pin_hash")
        private val KEY_BACKEND_URL = stringPreferencesKey("enc_backend_base_url")
        private val KEY_BACKEND_DISABLED = booleanPreferencesKey("backend_default_disabled")

        private val KEY_ONBOARDING_DONE = booleanPreferencesKey("onboarding_completed")
        private val KEY_AUTO_REFRESH = booleanPreferencesKey("auto_refresh_enabled")
        private val KEY_TIMEZONE_ID = stringPreferencesKey("selected_timezone_id")
        private val KEY_LAST_SYNC_MS = longPreferencesKey("last_external_sync_ms")

        private val PLACEHOLDER_PREFIXES = listOf("YOUR_", "MY_", "REPLACE_", "ENTER_", "CHANGE_")
    }

    private fun preferenceKeyFor(provider: ApiProvider): Preferences.Key<String> = when (provider) {
        ApiProvider.SPORTSTATSAPI -> KEY_SPORTSTATS
        ApiProvider.SPORTMONKS -> KEY_SPORTMONKS
        ApiProvider.GROQ -> KEY_GROQ
    }

    private fun isUsableKey(value: String): Boolean {
        val trimmed = value.trim()
        if (trimmed.length < 8) return false
        val upper = trimmed.uppercase()
        return PLACEHOLDER_PREFIXES.none { upper.startsWith(it) }
    }

    private fun getOrCreateMasterKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
        if (existing != null) return existing.secretKey

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private fun encrypt(plainText: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateMasterKey())
        val iv = cipher.iv
        val cipherBytes = cipher.doFinal(plainText.toByteArray(StandardCharsets.UTF_8))
        val combined = ByteArray(1 + iv.size + cipherBytes.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(cipherBytes, 0, combined, 1 + iv.size, cipherBytes.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): String? {
        return try {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            if (combined.size < 14) return null
            val ivSize = combined[0].toInt() and 0xFF
            if (ivSize <= 0 || combined.size <= 1 + ivSize) return null
            val iv = combined.copyOfRange(1, 1 + ivSize)
            val cipherBytes = combined.copyOfRange(1 + ivSize, combined.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            val spec = GCMParameterSpec(GCM_TAG_BITS, iv)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateMasterKey(), spec)
            String(cipher.doFinal(cipherBytes), StandardCharsets.UTF_8)
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun saveApiKey(provider: ApiProvider, rawKey: String): Boolean {
        val clean = rawKey.trim()
        if (!isUsableKey(clean)) return false
        val encrypted = encrypt(clean)
        context.goscoraDataStore.edit { prefs ->
            prefs[preferenceKeyFor(provider)] = encrypted
        }
        return true
    }

    suspend fun clearApiKey(provider: ApiProvider) {
        context.goscoraDataStore.edit { prefs ->
            prefs.remove(preferenceKeyFor(provider))
        }
    }

    /** Reads only encrypted administrator-saved credentials. Never reads bundled BuildConfig secrets. */
    suspend fun getApiKey(provider: ApiProvider): String? {
        val prefs = context.goscoraDataStore.data.first()
        val enc = prefs[preferenceKeyFor(provider)] ?: return null
        val decrypted = decrypt(enc)
        return if (!decrypted.isNullOrBlank() && isUsableKey(decrypted)) decrypted else null
    }

    suspend fun getKeySource(provider: ApiProvider): KeySource {
        val hasKey = getApiKey(provider) != null
        return if (hasKey) KeySource.SECURE_STORE else KeySource.NONE
    }

    fun maskKeyForStatus(hasKey: Boolean, source: KeySource): String {
        if (!hasKey || source == KeySource.NONE) return ""
        return "•••••••••••••••• (Encrypted)"
    }

    suspend fun saveBackendUrl(cleanHttpsUrl: String) {
        val encrypted = encrypt(cleanHttpsUrl.trim().trimEnd('/'))
        context.goscoraDataStore.edit { prefs ->
            prefs[KEY_BACKEND_URL] = encrypted
            prefs[KEY_BACKEND_DISABLED] = false
        }
    }

    suspend fun getBackendUrl(): String? {
        val prefs = context.goscoraDataStore.data.first()
        val enc = prefs[KEY_BACKEND_URL]
        if (!enc.isNullOrBlank()) {
            val custom = decrypt(enc)?.trim()?.trimEnd('/')?.takeIf { it.startsWith("https://", ignoreCase = true) }
            if (custom != null) return custom
        }
        val disabled = prefs[KEY_BACKEND_DISABLED] ?: false
        return if (disabled) null else GoscoraBackendClient.DEFAULT_PRODUCTION_BACKEND_URL
    }

    suspend fun clearBackendUrl() {
        context.goscoraDataStore.edit { prefs ->
            prefs.remove(KEY_BACKEND_URL)
            prefs[KEY_BACKEND_DISABLED] = true
        }
    }

    suspend fun resetBackendToDefault() {
        context.goscoraDataStore.edit { prefs ->
            prefs.remove(KEY_BACKEND_URL)
            prefs[KEY_BACKEND_DISABLED] = false
        }
    }

    // Salted SHA-256 administrator passcode protection (no hardcoded PIN)
    suspend fun hasAdminPasscode(): Boolean {
        val prefs = context.goscoraDataStore.data.first()
        return !prefs[KEY_ADMIN_HASH].isNullOrBlank() && !prefs[KEY_ADMIN_SALT].isNullOrBlank()
    }

    suspend fun setAdminPasscode(passcode: String): Boolean {
        val clean = passcode.trim()
        if (clean.length < 4) return false
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val saltB64 = Base64.encodeToString(salt, Base64.NO_WRAP)
        val hashB64 = hashPasscode(clean, salt)
        context.goscoraDataStore.edit { prefs ->
            prefs[KEY_ADMIN_SALT] = saltB64
            prefs[KEY_ADMIN_HASH] = hashB64
        }
        return true
    }

    suspend fun verifyAdminPasscode(passcode: String): Boolean {
        val prefs = context.goscoraDataStore.data.first()
        val saltB64 = prefs[KEY_ADMIN_SALT] ?: return false
        val expectedHash = prefs[KEY_ADMIN_HASH] ?: return false
        val salt = runCatching { Base64.decode(saltB64, Base64.NO_WRAP) }.getOrNull() ?: return false
        val actualHash = hashPasscode(passcode.trim(), salt)
        return MessageDigest.isEqual(
            expectedHash.toByteArray(StandardCharsets.UTF_8),
            actualHash.toByteArray(StandardCharsets.UTF_8)
        )
    }

    private fun hashPasscode(passcode: String, salt: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(salt)
        val bytes = digest.digest(passcode.toByteArray(StandardCharsets.UTF_8))
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    val onboardingCompletedFlow: Flow<Boolean> = context.goscoraDataStore.data.map { prefs ->
        prefs[KEY_ONBOARDING_DONE] ?: true
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.goscoraDataStore.edit { it[KEY_ONBOARDING_DONE] = completed }
    }

    val autoRefreshEnabledFlow: Flow<Boolean> = context.goscoraDataStore.data.map { prefs ->
        prefs[KEY_AUTO_REFRESH] ?: true
    }

    suspend fun setAutoRefreshEnabled(enabled: Boolean) {
        context.goscoraDataStore.edit { it[KEY_AUTO_REFRESH] = enabled }
    }

    val timezoneIdFlow: Flow<String> = context.goscoraDataStore.data.map { prefs ->
        prefs[KEY_TIMEZONE_ID] ?: TimeZone.getDefault().id
    }

    suspend fun setTimezoneId(zoneId: String) {
        context.goscoraDataStore.edit { it[KEY_TIMEZONE_ID] = zoneId }
    }

    val lastExternalSyncFlow: Flow<Long> = context.goscoraDataStore.data.map { prefs ->
        prefs[KEY_LAST_SYNC_MS] ?: 0L
    }

    suspend fun setLastExternalSync(epochMs: Long) {
        context.goscoraDataStore.edit { it[KEY_LAST_SYNC_MS] = epochMs }
    }
}
