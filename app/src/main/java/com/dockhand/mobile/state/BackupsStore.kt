package com.dockhand.mobile.state

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.dockhand.mobile.data.models.*
import com.dockhand.mobile.data.network.dockhandUserFacingMessage
import com.dockhand.mobile.data.network.isDockhandCancellation
import kotlinx.coroutines.delay

enum class BackupRunState(val title: String) {
    SUCCESS("Succeeded"),
    WARNING("Warning"),
    SKIPPED("Skipped"),
    FAILED("Failed"),
    NEVER("Never run");

    companion object {
        fun fromRaw(status: String?): BackupRunState = when (status?.trim()?.lowercase()) {
            null, "" -> NEVER
            "success", "completed" -> SUCCESS
            "warning" -> WARNING
            "skipped" -> SKIPPED
            else -> FAILED
        }
    }
}

class BackupsStore {
    var isAvailable by mutableStateOf<Boolean?>(null)
        private set
    var configs by mutableStateOf<List<BackupConfigSnapshot>>(emptyList())
        private set
    var destinations by mutableStateOf<List<BackupDestinationSnapshot>>(emptyList())
        private set
    var testingDestinationId by mutableStateOf<Int?>(null)
        private set
    var isLoading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
    var actionMessage by mutableStateOf<String?>(null)
    var runningConfigId by mutableStateOf<Int?>(null)
        private set
    var runSteps by mutableStateOf<List<String>>(emptyList())
        private set

    private var loadedScopeId: String? = null

    val failedCount: Int
        get() = configs.count { BackupRunState.fromRaw(it.lastBackupStatus) == BackupRunState.FAILED }

    fun destination(id: Int): BackupDestinationSnapshot? = destinations.firstOrNull { it.id == id }

    suspend fun load(appModel: AppModel) {
        val scopeId = appModel.connectionScopeId
        val baseUrl = appModel.normalizedBaseUrl
        val envId = appModel.selectedEnvironment?.id
        if (baseUrl == null || envId == null) {
            reset()
            return
        }
        if (loadedScopeId != scopeId) {
            reset()
            loadedScopeId = scopeId
        }
        isLoading = true
        error = null
        try {
            val svc = appModel.service(baseUrl)
            val loaded = svc.fetchBackupConfigs(envId)
            if (scopeId != appModel.connectionScopeId) return
            if (loaded == null) {
                isAvailable = false
                configs = emptyList()
                return
            }
            val loadedDests = runCatching { svc.fetchBackupDestinations(envId) }.getOrNull() ?: destinations
            if (scopeId != appModel.connectionScopeId) return
            isAvailable = true
            destinations = loadedDests.sortedBy { it.name.lowercase() }
            configs = loaded.sortedBy { it.targetName.lowercase() }
        } catch (e: Throwable) {
            if (!e.isDockhandCancellation && scopeId == appModel.connectionScopeId) {
                error = e.dockhandUserFacingMessage
            }
        } finally {
            isLoading = false
        }
    }

    suspend fun run(config: BackupConfigSnapshot, appModel: AppModel) {
        if (runningConfigId != null) return
        val baseUrl = appModel.normalizedBaseUrl ?: return
        val scopeId = appModel.connectionScopeId
        runningConfigId = config.id
        runSteps = listOf("Starting backup…")
        actionMessage = null
        error = null
        try {
            val svc = appModel.service(baseUrl)
            val jobId = svc.startBackupRun(config.id)
            var snap = svc.fetchBackupRunJob(jobId)
            while (snap.status == "running") {
                if (scopeId != appModel.connectionScopeId) return
                if (snap.messages.isNotEmpty() && snap.messages != runSteps) {
                    runSteps = snap.messages
                }
                delay(1000)
                snap = svc.fetchBackupRunJob(jobId)
            }
            if (scopeId != appModel.connectionScopeId) return
            applyResult(snap, config.targetName)
            load(appModel)
            if (BackupRunState.fromRaw(snap.resultStatus ?: snap.status) == BackupRunState.FAILED) {
                applyResult(snap, config.targetName)
            }
        } catch (e: Throwable) {
            if (!e.isDockhandCancellation) error = e.dockhandUserFacingMessage
        } finally {
            runningConfigId = null
            runSteps = emptyList()
        }
    }

    suspend fun stop(config: BackupConfigSnapshot, appModel: AppModel) {
        val baseUrl = appModel.normalizedBaseUrl ?: return
        val envId = appModel.selectedEnvironment?.id ?: return
        try {
            appModel.service(baseUrl).stopBackupRun(config.id, envId)
        } catch (e: Throwable) {
            if (!e.isDockhandCancellation) error = e.dockhandUserFacingMessage
        }
    }

    suspend fun testDestination(dest: BackupDestinationSnapshot, appModel: AppModel) {
        if (testingDestinationId != null) return
        val baseUrl = appModel.normalizedBaseUrl ?: return
        val envId = appModel.selectedEnvironment?.id ?: return
        testingDestinationId = dest.id
        error = null
        actionMessage = null
        try {
            val failure = appModel.service(baseUrl).testBackupDestination(dest.id, envId)
            load(appModel)
            if (failure != null) {
                error = "${dest.name} is not reachable: $failure"
            } else {
                actionMessage = "${dest.name} is reachable"
            }
        } catch (e: Throwable) {
            if (!e.isDockhandCancellation) error = e.dockhandUserFacingMessage
        } finally {
            testingDestinationId = null
        }
    }

    private fun applyResult(snap: BackupRunJobSnapshot, targetName: String) {
        val detail = snap.resultDetail ?: "See Dockhand for details"
        when (BackupRunState.fromRaw(snap.resultStatus ?: snap.status)) {
            BackupRunState.SUCCESS -> actionMessage = "$targetName backed up"
            BackupRunState.WARNING -> actionMessage = "$targetName backed up with a warning: $detail"
            BackupRunState.SKIPPED -> actionMessage = "$targetName backup skipped: $detail"
            BackupRunState.FAILED, BackupRunState.NEVER -> error = "$targetName backup failed: $detail"
        }
    }

    private fun reset() {
        isAvailable = null
        configs = emptyList()
        destinations = emptyList()
        error = null
        actionMessage = null
    }
}
