package com.dockhand.mobile.state

import android.os.SystemClock
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.dockhand.mobile.data.storage.PreferencesStore
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

enum class AppLockDelay(val seconds: Int, val title: String) {
    IMMEDIATELY(0, "Immediately"),
    ONE_MINUTE(60, "1 minute"),
    FIVE_MINUTES(300, "5 minutes");

    companion object {
        fun fromSeconds(value: Int): AppLockDelay =
            entries.firstOrNull { it.seconds == value } ?: IMMEDIATELY
    }
}

enum class AppLockAuthResult {
    SUCCESS,
    FAILED,
    UNAVAILABLE
}

class AppLockManager(private val preferences: PreferencesStore) {
    var isEnabled by mutableStateOf(preferences.appLockEnabled)
        private set
    var delay by mutableStateOf(AppLockDelay.fromSeconds(preferences.appLockDelaySeconds))
        private set
    var protectsSensitiveActions by mutableStateOf(preferences.appLockProtectsSensitiveActions)
        private set
    var isLocked by mutableStateOf(preferences.appLockEnabled)
        private set
    var isObscured by mutableStateOf(false)
        private set
    var settingsError by mutableStateOf<String?>(null)
        private set

    private var isAuthenticating = false
    private var shouldPromptOnResume = preferences.appLockEnabled
    private var backgroundedAtElapsedMs: Long? = null

    val isCovered: Boolean get() = isLocked || isObscured

    fun onPause() {
        if (isEnabled && !isAuthenticating) {
            isObscured = true
        }
    }

    fun onStop() {
        if (!isEnabled) return
        isObscured = true
        backgroundedAtElapsedMs = SystemClock.elapsedRealtime()
        if (delay == AppLockDelay.IMMEDIATELY) {
            isLocked = true
        }
    }

    fun onStart() {
        val bgAt = backgroundedAtElapsedMs
        if (isEnabled && bgAt != null) {
            val elapsedSeconds = (SystemClock.elapsedRealtime() - bgAt) / 1000L
            if (elapsedSeconds >= delay.seconds) {
                isLocked = true
            }
        }
        backgroundedAtElapsedMs = null
        shouldPromptOnResume = isLocked
    }

    suspend fun onResume(activity: FragmentActivity) {
        isObscured = false
        if (isLocked && shouldPromptOnResume) {
            shouldPromptOnResume = false
            unlock(activity)
        }
    }

    suspend fun unlock(activity: FragmentActivity) {
        if (!isLocked) return
        when (authenticate(activity, "Unlock Dockhand", "Use biometrics or device passcode to unlock")) {
            AppLockAuthResult.SUCCESS, AppLockAuthResult.UNAVAILABLE -> isLocked = false
            AppLockAuthResult.FAILED -> Unit
        }
    }

    suspend fun authorizeSensitiveAction(activity: FragmentActivity?): Boolean {
        if (!protectsSensitiveActions) return true
        if (activity == null) return false
        return authenticate(
            activity,
            "Confirm sensitive action",
            "Authenticate to proceed with this action"
        ) != AppLockAuthResult.FAILED
    }

    suspend fun setEnabled(activity: FragmentActivity?, enabled: Boolean) {
        if (enabled == isEnabled) return
        if (!authorizeSettingsChange(activity, requiresPasscode = enabled)) return
        isEnabled = enabled
        preferences.appLockEnabled = enabled
        if (!enabled) isLocked = false
    }

    suspend fun setProtectsSensitiveActions(activity: FragmentActivity?, enabled: Boolean) {
        if (enabled == protectsSensitiveActions) return
        if (!authorizeSettingsChange(activity, requiresPasscode = enabled)) return
        protectsSensitiveActions = enabled
        preferences.appLockProtectsSensitiveActions = enabled
    }

    suspend fun setDelay(activity: FragmentActivity?, newDelay: AppLockDelay) {
        if (newDelay == delay) return
        if (newDelay.seconds > delay.seconds) {
            if (!authorizeSettingsChange(activity, requiresPasscode = false)) return
        }
        delay = newDelay
        preferences.appLockDelaySeconds = newDelay.seconds
    }

    private suspend fun authorizeSettingsChange(
        activity: FragmentActivity?,
        requiresPasscode: Boolean
    ): Boolean {
        settingsError = null
        if (activity == null) return false
        return when (authenticate(activity, "Change app lock settings", "Authenticate to update security settings")) {
            AppLockAuthResult.SUCCESS -> true
            AppLockAuthResult.UNAVAILABLE -> {
                if (requiresPasscode) {
                    settingsError = "Set a screen lock (PIN, pattern, or biometrics) in Android Settings to use this option."
                }
                !requiresPasscode
            }
            AppLockAuthResult.FAILED -> false
        }
    }

    private suspend fun authenticate(
        activity: FragmentActivity,
        title: String,
        subtitle: String
    ): AppLockAuthResult {
        if (isAuthenticating) return AppLockAuthResult.FAILED
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_WEAK or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL
        val manager = BiometricManager.from(activity)
        val canAuth = manager.canAuthenticate(authenticators)
        if (canAuth != BiometricManager.BIOMETRIC_SUCCESS) {
            return AppLockAuthResult.UNAVAILABLE
        }

        isAuthenticating = true
        return try {
            suspendCancellableCoroutine { cont ->
                val executor = ContextCompat.getMainExecutor(activity)
                val prompt = BiometricPrompt(
                    activity,
                    executor,
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                            if (cont.isActive) cont.resume(AppLockAuthResult.SUCCESS)
                        }

                        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                            if (cont.isActive) cont.resume(AppLockAuthResult.FAILED)
                        }

                        override fun onAuthenticationFailed() {
                            // Keep waiting until cancel or success.
                        }
                    }
                )
                val info = BiometricPrompt.PromptInfo.Builder()
                    .setTitle(title)
                    .setSubtitle(subtitle)
                    .setAllowedAuthenticators(authenticators)
                    .build()
                prompt.authenticate(info)
            }
        } finally {
            isAuthenticating = false
        }
    }
}
