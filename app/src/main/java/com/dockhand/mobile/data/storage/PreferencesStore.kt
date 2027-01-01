package com.dockhand.mobile.data.storage

import android.content.Context
import android.content.SharedPreferences
import com.dockhand.mobile.data.models.CachedDashboardSnapshot
import com.dockhand.mobile.data.models.DockhandServerProfile
import com.dockhand.mobile.data.network.DockhandHttpClient
import kotlinx.serialization.encodeToString

class PreferencesStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("dockhand_mobile_prefs", Context.MODE_PRIVATE)
    private val json = DockhandHttpClient.json

    var serverProfiles: List<DockhandServerProfile>
        get() {
            val raw = prefs.getString(KEY_SERVER_PROFILES, null) ?: return emptyList()
            return runCatching { json.decodeFromString<List<DockhandServerProfile>>(raw) }.getOrDefault(emptyList())
        }
        set(value) {
            prefs.edit().putString(KEY_SERVER_PROFILES, json.encodeToString(value)).apply()
        }

    var selectedProfileId: String?
        get() = prefs.getString(KEY_SELECTED_PROFILE_ID, null)
        set(value) {
            prefs.edit().putString(KEY_SELECTED_PROFILE_ID, value).apply()
        }

    var showsServerPickerInHeader: Boolean
        get() = prefs.getBoolean(KEY_SHOWS_SERVER_PICKER, false)
        set(value) {
            prefs.edit().putBoolean(KEY_SHOWS_SERVER_PICKER, value).apply()
        }

    var appLockEnabled: Boolean
        get() = prefs.getBoolean(KEY_APPLOCK_ENABLED, false)
        set(value) {
            prefs.edit().putBoolean(KEY_APPLOCK_ENABLED, value).apply()
        }

    var appLockDelaySeconds: Int
        get() = prefs.getInt(KEY_APPLOCK_DELAY, 0)
        set(value) {
            prefs.edit().putInt(KEY_APPLOCK_DELAY, value).apply()
        }

    var appLockProtectsSensitiveActions: Boolean
        get() = prefs.getBoolean(KEY_APPLOCK_SENSITIVE, false)
        set(value) {
            prefs.edit().putBoolean(KEY_APPLOCK_SENSITIVE, value).apply()
        }

    fun selectedEnvironmentId(profileId: String): Int? {
        val key = "selected_env_$profileId"
        return if (prefs.contains(key)) prefs.getInt(key, -1).takeIf { it >= 0 } else null
    }

    fun setSelectedEnvironmentId(environmentId: Int?, profileId: String) {
        val key = "selected_env_$profileId"
        if (environmentId == null) {
            prefs.edit().remove(key).apply()
        } else {
            prefs.edit().putInt(key, environmentId).apply()
        }
    }

    fun removeSelectedEnvironmentId(profileId: String) {
        prefs.edit().remove("selected_env_$profileId").apply()
    }

    fun cachedDashboardSnapshot(profileId: String, environmentId: Int): CachedDashboardSnapshot? {
        val raw = prefs.getString("dash_cache_${profileId}_$environmentId", null) ?: return null
        return runCatching { json.decodeFromString<CachedDashboardSnapshot>(raw) }.getOrNull()
    }

    fun setCachedDashboardSnapshot(
        snapshot: CachedDashboardSnapshot,
        profileId: String,
        environmentId: Int
    ) {
        prefs.edit()
            .putString("dash_cache_${profileId}_$environmentId", json.encodeToString(snapshot))
            .apply()
    }

    fun removeCachedDashboardSnapshots(profileId: String) {
        val prefix = "dash_cache_${profileId}_"
        val editor = prefs.edit()
        prefs.all.keys.filter { it.startsWith(prefix) }.forEach { editor.remove(it) }
        editor.apply()
    }

    fun shellPreference(key: String, default: String): String =
        prefs.getString(key, default) ?: default

    fun setShellPreference(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }

    fun loadCustomShellUsers(): List<String> =
        prefs.getStringSet(KEY_CUSTOM_SHELL_USERS, emptySet())?.sorted().orEmpty()

    fun saveCustomShellUsers(users: List<String>) {
        prefs.edit().putStringSet(KEY_CUSTOM_SHELL_USERS, users.toSet()).apply()
    }

    companion object {
        private const val KEY_SERVER_PROFILES = "server_profiles"
        private const val KEY_SELECTED_PROFILE_ID = "selected_profile_id"
        private const val KEY_SHOWS_SERVER_PICKER = "shows_server_picker_in_header"
        private const val KEY_APPLOCK_ENABLED = "applock_enabled"
        private const val KEY_APPLOCK_DELAY = "applock_delay"
        private const val KEY_APPLOCK_SENSITIVE = "applock_sensitive"
        private const val KEY_CUSTOM_SHELL_USERS = "custom_shell_users"
    }
}
