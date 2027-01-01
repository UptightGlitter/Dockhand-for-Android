package com.dockhand.mobile.state

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.dockhand.mobile.data.models.*
import com.dockhand.mobile.data.network.DockhandServiceError
import com.dockhand.mobile.data.network.dockhandUserFacingMessage
import com.dockhand.mobile.data.network.isDockhandCancellation
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import java.util.UUID

class DashboardStore {
    private var loadToken = UUID.randomUUID().toString()
    var snapshot by mutableStateOf<DashboardEnvironmentSnapshot?>(null)
        private set
    var host by mutableStateOf<DashboardHostSnapshot?>(null)
        private set
    var isLoading by mutableStateOf(false)
        private set
    var isRefreshingCachedSnapshot by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var lastUpdatedMs by mutableStateOf<Long?>(null)
        private set
    var isShowingCachedSnapshot by mutableStateOf(false)
        private set

    fun restoreCachedSnapshot(appModel: AppModel) {
        val profileId = appModel.selectedProfileId
        val envId = appModel.selectedEnvironment?.id
        val cached = if (profileId != null && envId != null) {
            appModel.preferences.cachedDashboardSnapshot(profileId, envId)
        } else null
        if (cached == null) {
            snapshot = null
            host = null
            lastUpdatedMs = null
            isShowingCachedSnapshot = false
            return
        }
        snapshot = cached.snapshot
        host = cached.host
        lastUpdatedMs = cached.lastUpdatedEpochMs
        error = null
        isShowingCachedSnapshot = true
    }

    suspend fun load(appModel: AppModel, showLoading: Boolean = true) {
        val token = UUID.randomUUID().toString()
        loadToken = token
        val scope = appModel.connectionScope
        fun isCurrent() = token == loadToken && appModel.isCurrentScope(scope)

        val baseUrl = appModel.normalizedBaseUrl
        val profileId = appModel.selectedProfileId
        val envId = appModel.selectedEnvironment?.id
        if (baseUrl == null || profileId == null || envId == null) {
            snapshot = null
            host = null
            error = null
            lastUpdatedMs = null
            isShowingCachedSnapshot = false
            isLoading = false
            isRefreshingCachedSnapshot = false
            return
        }

        isLoading = showLoading && snapshot == null
        isRefreshingCachedSnapshot = snapshot != null && isShowingCachedSnapshot
        error = null

        try {
            val svc = appModel.service(baseUrl)
            val stats = svc.fetchDashboardStats(envId)
            if (!isCurrent()) return
            snapshot = stats
            val now = System.currentTimeMillis()
            lastUpdatedMs = now
            isShowingCachedSnapshot = false
            val loadedHost = runCatching { svc.fetchDashboardHost(envId) }.getOrNull()
            if (!isCurrent()) return
            host = loadedHost
            appModel.preferences.setCachedDashboardSnapshot(
                CachedDashboardSnapshot(stats, loadedHost, now),
                profileId,
                envId
            )
        } catch (e: Throwable) {
            if (!isCurrent() || e.isDockhandCancellation) return
            error = e.dockhandUserFacingMessage
            if (snapshot == null) {
                host = null
                lastUpdatedMs = null
                isShowingCachedSnapshot = false
            }
        } finally {
            if (token == loadToken) {
                isLoading = false
                isRefreshingCachedSnapshot = false
            }
        }
    }
}

class DashboardResourceDetailStore {
    var pendingUpdates by mutableStateOf<List<PendingContainerUpdate>>(emptyList())
        private set
    var serverVersion by mutableStateOf<String?>(null)
        private set
    var volumes by mutableStateOf<List<VolumeSnapshot>>(emptyList())
        private set
    var networks by mutableStateOf<List<NetworkSnapshot>>(emptyList())
        private set
    var activity by mutableStateOf(ContainerActivitySnapshot())
        private set
    var stacks by mutableStateOf<List<StackSummary>>(emptyList())
        private set
    var isLoading by mutableStateOf(false)
        private set
    var isCheckingUpdates by mutableStateOf(false)
        private set
    var isUpdatingContainers by mutableStateOf(false)
        private set
    var updatingContainerIds by mutableStateOf<Set<String>>(emptySet())
        private set
    var completedUpdateIds by mutableStateOf<Set<String>>(emptySet())
        private set
    var containerUpdateMessage by mutableStateOf("")
        private set
    var containerUpdateOutput by mutableStateOf<List<String>>(emptyList())
        private set
    var updateCheckProgress by mutableStateOf<Float?>(null)
        private set
    var operationMessage by mutableStateOf<String?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    private var loadedUpdatesScopeId: String? = null
    private var checkedUpdatesScopeId: String? = null
    private var lastCheckUpdatesFound: Int? = null

    val lastCheckFoundNoUpdates: Boolean
        get() = checkedUpdatesScopeId != null && checkedUpdatesScopeId == loadedUpdatesScopeId && lastCheckUpdatesFound == 0

    suspend fun loadUpdates(appModel: AppModel) {
        val scopeId = appModel.connectionScopeId
        if (scopeId != loadedUpdatesScopeId) {
            loadedUpdatesScopeId = scopeId
            checkedUpdatesScopeId = null
            lastCheckUpdatesFound = null
            isCheckingUpdates = false
            updateCheckProgress = null
            operationMessage = null
        }
        val baseUrl = appModel.normalizedBaseUrl
        val envId = appModel.selectedEnvironment?.id
        if (baseUrl == null || envId == null) {
            pendingUpdates = emptyList()
            stacks = emptyList()
            return
        }
        isLoading = true
        error = null
        try {
            val svc = appModel.service(baseUrl)
            coroutineScope {
                val uDef = async { svc.fetchPendingContainerUpdates(envId) }
                val sDef = async { svc.fetchStacks(envId) }
                val cDef = async { svc.fetchContainers(envId) }
                val updates = uDef.await()
                val loadedStacks = sDef.await()
                val containers = cDef.await()
                if (scopeId != appModel.connectionScopeId) return@coroutineScope
                pendingUpdates = PendingContainerUpdate.actionable(
                    updates,
                    containers.map { it.id }.toSet()
                ).sortedBy { it.containerName.lowercase() }
                stacks = loadedStacks
                val host = runCatching { svc.fetchDashboardHost(envId) }.getOrNull()
                serverVersion = host?.dockhand?.version
                    ?: runCatching { svc.fetchDockhandChangelog(envId, null).firstOrNull()?.version }.getOrNull()
            }
        } catch (e: Throwable) {
            if (!e.isDockhandCancellation && scopeId == appModel.connectionScopeId) {
                error = e.dockhandUserFacingMessage
            }
        } finally {
            isLoading = false
        }
    }

    suspend fun checkForUpdates(appModel: AppModel) {
        if (isCheckingUpdates || isUpdatingContainers) return
        val baseUrl = appModel.normalizedBaseUrl ?: return
        val envId = appModel.selectedEnvironment?.id ?: return
        val scopeId = appModel.connectionScopeId
        isCheckingUpdates = true
        updateCheckProgress = null
        operationMessage = null
        error = null
        try {
            val svc = appModel.service(baseUrl)
            val result = when (val op = svc.startContainerUpdateCheck(envId)) {
                is ContainerUpdateCheckOperation.Completed -> {
                    updateCheckProgress = 1f
                    op.result
                }
                is ContainerUpdateCheckOperation.Job -> {
                    var cursor = 0
                    while (true) {
                        if (scopeId != appModel.connectionScopeId) return
                        val snap = svc.fetchContainerUpdateCheckJob(op.jobId)
                        if (cursor < snap.lines.size) {
                            for (i in cursor until snap.lines.size) {
                                val c = snap.lines[i].data.checked
                                val t = snap.lines[i].data.total
                                if (c != null && t != null && t > 0) {
                                    updateCheckProgress = (c.toFloat() / t.toFloat()).coerceIn(0f, 1f)
                                }
                            }
                            cursor = snap.lines.size
                        }
                        if (snap.status != "running") {
                            if (snap.status == "error" || snap.result == null) {
                                throw DockhandServiceError.Message("Update check failed")
                            }
                            updateCheckProgress = 1f
                            break
                        }
                        delay(500)
                    }
                    svc.fetchContainerUpdateCheckJob(op.jobId).result ?: ContainerUpdateCheckResult()
                }
            }
            if (scopeId != appModel.connectionScopeId) return
            checkedUpdatesScopeId = scopeId
            lastCheckUpdatesFound = result.updatesFound
            appModel.requestDashboardRefresh()
            loadUpdates(appModel)
            operationMessage = "${result.updatesFound} updates found after checking ${result.total} containers"
        } catch (e: Throwable) {
            if (!e.isDockhandCancellation && scopeId == appModel.connectionScopeId) {
                error = e.dockhandUserFacingMessage
            }
        } finally {
            isCheckingUpdates = false
        }
    }

    suspend fun updateContainers(updates: List<PendingContainerUpdate>, appModel: AppModel) {
        if (updates.isEmpty() || isUpdatingContainers || isCheckingUpdates) return
        val baseUrl = appModel.normalizedBaseUrl ?: return
        val envId = appModel.selectedEnvironment?.id ?: return
        val scope = appModel.connectionScope
        isUpdatingContainers = true
        updatingContainerIds = updates.map { it.containerId }.toSet()
        completedUpdateIds = emptySet()
        containerUpdateMessage = "Updating containers…"
        containerUpdateOutput = emptyList()
        operationMessage = null
        error = null
        try {
            val svc = appModel.service(baseUrl)
            val response = svc.updateContainersWithProgress(updates.map { it.containerId }, envId) { event ->
                if (!appModel.isCurrentScope(scope)) return@updateContainersWithProgress
                if (event.type == "heartbeat") return@updateContainersWithProgress
                if (event.isTerminalContainerStep && event.containerId != null) {
                    completedUpdateIds = completedUpdateIds + event.containerId
                }
                if (event.type !in setOf("pull_log", "scan_log", "complete")) {
                    containerUpdateMessage = event.displayMessage
                }
                val line = event.message ?: event.error ?: listOfNotNull(event.pullStatus, event.pullProgress).joinToString(" ")
                if (line.isNotBlank() && containerUpdateOutput.lastOrNull() != line) {
                    containerUpdateOutput = (containerUpdateOutput + line).takeLast(200)
                }
            }
            if (!appModel.isCurrentScope(scope)) return
            containerUpdateMessage = "Refreshing container updates…"
            appModel.requestDashboardRefresh()
            loadUpdates(appModel)
            if (response.summary.success > 0) {
                operationMessage = "${response.summary.success} containers updated"
            }
            response.failureDetails?.let { failures ->
                error = "${response.summary.failed} of ${response.summary.total} containers failed to update:\n$failures"
            }
        } catch (e: Throwable) {
            if (!e.isDockhandCancellation && appModel.isCurrentScope(scope)) {
                error = e.dockhandUserFacingMessage
            }
        } finally {
            isUpdatingContainers = false
            updatingContainerIds = emptySet()
        }
    }

    suspend fun loadVolumes(appModel: AppModel) {
        val baseUrl = appModel.normalizedBaseUrl
        val envId = appModel.selectedEnvironment?.id
        if (baseUrl == null || envId == null) {
            volumes = emptyList()
            stacks = emptyList()
            return
        }
        isLoading = true
        error = null
        try {
            val svc = appModel.service(baseUrl)
            coroutineScope {
                val vDef = async { svc.fetchVolumes(envId) }
                val sDef = async { svc.fetchStacks(envId) }
                volumes = vDef.await().sortedBy { it.name.lowercase() }
                stacks = sDef.await()
            }
        } catch (e: Throwable) {
            if (!e.isDockhandCancellation) error = e.dockhandUserFacingMessage
        } finally {
            isLoading = false
        }
    }

    suspend fun loadNetworks(appModel: AppModel) {
        val baseUrl = appModel.normalizedBaseUrl
        val envId = appModel.selectedEnvironment?.id
        if (baseUrl == null || envId == null) {
            networks = emptyList()
            stacks = emptyList()
            return
        }
        isLoading = true
        error = null
        try {
            val svc = appModel.service(baseUrl)
            coroutineScope {
                val nDef = async { svc.fetchNetworks(envId) }
                val sDef = async { svc.fetchStacks(envId) }
                networks = nDef.await().sortedBy { it.name.lowercase() }
                stacks = sDef.await()
            }
        } catch (e: Throwable) {
            if (!e.isDockhandCancellation) error = e.dockhandUserFacingMessage
        } finally {
            isLoading = false
        }
    }

    suspend fun loadActivity(appModel: AppModel) {
        val baseUrl = appModel.normalizedBaseUrl
        val envId = appModel.selectedEnvironment?.id
        if (baseUrl == null || envId == null) {
            activity = ContainerActivitySnapshot()
            stacks = emptyList()
            return
        }
        isLoading = true
        error = null
        try {
            val svc = appModel.service(baseUrl)
            coroutineScope {
                val aDef = async { svc.fetchContainerActivity(envId) }
                val sDef = async { svc.fetchStacks(envId) }
                activity = aDef.await()
                stacks = sDef.await()
            }
        } catch (e: Throwable) {
            if (!e.isDockhandCancellation) error = e.dockhandUserFacingMessage
        } finally {
            isLoading = false
        }
    }

    fun stackNames(containerId: String): List<String> =
        stacks.filter { st -> st.containerDetails.any { it.id == containerId } }
            .map { it.name }
            .sortedBy { it.lowercase() }
}
