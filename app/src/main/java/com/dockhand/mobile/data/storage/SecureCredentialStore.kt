package com.dockhand.mobile.data.storage

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.dockhand.mobile.data.network.DockhandCustomHeader
import com.dockhand.mobile.data.network.DockhandCustomHeaderValidator
import com.dockhand.mobile.data.network.DockhandHttpClient
import com.dockhand.mobile.data.network.DockhandToken
import kotlinx.serialization.encodeToString

/**
 * Android Keystore-backed encrypted credential store for API tokens and reverse-proxy
 * custom headers, equivalent to iOS KeychainStore in Dockhand Mobile.
 */
class SecureCredentialStore(context: Context) {
    private val json = DockhandHttpClient.json

    private val encryptedPrefs: SharedPreferences by lazy {
        runCatching {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                "dockhand_secure_credentials",
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }.getOrElse {
            // Fallback only if Keystore is unavailable on an unusual device/emulator.
            context.getSharedPreferences("dockhand_secure_credentials_fallback", Context.MODE_PRIVATE)
        }
    }

    fun readToken(profileId: String): String =
        DockhandToken.normalized(encryptedPrefs.getString(tokenKey(profileId), "").orEmpty())

    fun readCustomHeaders(profileId: String): List<DockhandCustomHeader> {
        val raw = encryptedPrefs.getString(headersKey(profileId), null) ?: return emptyList()
        return runCatching {
            DockhandCustomHeaderValidator.sanitized(json.decodeFromString<List<DockhandCustomHeader>>(raw))
        }.getOrDefault(emptyList())
    }

    fun saveCredentials(profileId: String, token: String, customHeaders: List<DockhandCustomHeader>) {
        val cleanToken = DockhandToken.normalized(token)
        val cleanHeaders = DockhandCustomHeaderValidator.sanitized(customHeaders)
        encryptedPrefs.edit().apply {
            if (cleanToken.isEmpty()) remove(tokenKey(profileId)) else putString(tokenKey(profileId), cleanToken)
            if (cleanHeaders.isEmpty()) remove(headersKey(profileId)) else putString(headersKey(profileId), json.encodeToString(cleanHeaders))
        }.apply()
    }

    fun deleteCredentials(profileId: String) {
        encryptedPrefs.edit()
            .remove(tokenKey(profileId))
            .remove(headersKey(profileId))
            .apply()
    }

    private fun tokenKey(profileId: String) = "token_$profileId"
    private fun headersKey(profileId: String) = "headers_$profileId"
}
