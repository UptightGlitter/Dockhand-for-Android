package com.dockhand.mobile

import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.dockhand.mobile.ui.screens.DockhandRootScreen
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {
    private val app: DockhandApplication
        get() = application as DockhandApplication

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(0xFF0E121A.toInt()),
            navigationBarStyle = SystemBarStyle.dark(0xFF0E121A.toInt())
        )
        super.onCreate(savedInstanceState)

        setContent {
            DockhandRootScreen(
                appModel = app.appModel,
                appLock = app.appLockManager
            )
        }
    }

    override fun onStart() {
        super.onStart()
        app.appLockManager.onStart()
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch {
            app.appLockManager.onResume(this@MainActivity)
            app.appModel.recoverConnectionIfNeeded()
        }
    }

    override fun onPause() {
        app.appLockManager.onPause()
        super.onPause()
    }

    override fun onStop() {
        app.appLockManager.onStop()
        super.onStop()
    }
}
