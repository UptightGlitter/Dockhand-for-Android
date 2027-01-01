package com.dockhand.mobile

import android.app.Application
import com.dockhand.mobile.data.storage.PreferencesStore
import com.dockhand.mobile.data.storage.SecureCredentialStore
import com.dockhand.mobile.state.AppLockManager
import com.dockhand.mobile.state.AppModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class DockhandApplication : Application() {
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    lateinit var preferencesStore: PreferencesStore
        private set
    lateinit var credentialStore: SecureCredentialStore
        private set
    lateinit var appModel: AppModel
        private set
    lateinit var appLockManager: AppLockManager
        private set

    override fun onCreate() {
        super.onCreate()
        preferencesStore = PreferencesStore(this)
        credentialStore = SecureCredentialStore(this)
        appModel = AppModel(preferencesStore, credentialStore, applicationScope)
        appLockManager = AppLockManager(preferencesStore)
    }
}
