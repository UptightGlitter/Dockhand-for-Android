package com.dockhand.mobile

import android.graphics.Color
import android.os.Bundle
import android.view.WindowManager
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
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)

        setContent {
            val isLockEnabled = app.appLockManager.isEnabled
            androidx.compose.runtime.LaunchedEffect(isLockEnabled) {
                if (isLockEnabled) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }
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
