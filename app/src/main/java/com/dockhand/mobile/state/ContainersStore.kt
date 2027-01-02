package com.dockhand.mobile.state

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.dockhand.mobile.data.models.ContainerAction
import com.dockhand.mobile.data.models.ContainerUpdateCheckOperation
import com.dockhand.mobile.data.models.ContainerUpdateCheckResult
import com.dockhand.mobile.data.models.DockhandContainer
import com.dockhand.mobile.data.models.PendingContainerUpdate
import com.dockhand.mobile.data.network.DockhandServiceError
import com.dockhand.mobile.data.network.dockhandUserFacingMessage
import com.dockhand.mobile.data.network.isDockhandCancellation
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import java.util.UUID

class ContainersStore {
    var containers by mutableStateOf<List<DockhandContainer>>(emptyList())
        private set
    var pendingUpdates by mutableStateOf<Map<String, PendingContainerUpdate>>(emptyMap())
        private set
    var isLoading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
    var actionMessage by mutableStateOf<String?>(null)
    var activeActionId by mutableStateOf<String?>(null)
        private set
    var updatingContainerId by mutableStateOf<String?>(null)
        private set

    // Update check & batch update state for Containers tab
    var isCheckingUpdates by mutableStateOf(false)
        private set
    var updateCheckProgress by mutableStateOf<Float?>(null)
        private set
    var checkedContainersCount by mutableStateOf<Int?>(null)
        private set
    var checkedContainersTotal by mutableStateOf<Int?>(null)
        private set
    var isUpdatingBatch by mutableStateOf(false)
        private set
    var updatingContainerIds by mutableStateOf<Set<String>>(emptySet())
        private set
    var completedUpdateIds by mutableStateOf<Set<String>>(emptySet())
        private set
    var batchUpdateMessage by mutableStateOf("")
        private set
    var updateStatusBanner by mutableStateOf<String?>(null)
        private set
    var lastCheckFoundNoUpdates by mutableStateOf(false)
        private set

    private var listLoadToken = UUID.randomUUID().toString()
    private var loadedListScopeId: String? = null

    val sortedPendingUpdates: List<PendingContainerUpdate>
        get() = pendingUpdates.values.sortedBy { it.containerName.lowercase() }

    val isUpdateBusy: Boolean
        get() = isCheckingUpdates || isUpdatingBatch || updatingContainerId != null

    suspend fun load(appModel: AppModel) {
        val scope = appModel.connectionLoadId
        val token = UUID.randomUUID().toString()
        listLoadToken = token
        if (loadedListScopeId != scope) {
            containers = emptyList()
            pendingUpdates = emptyMap()
            updateStatusBanner = null
            lastCheckFoundNoUpdates = false
            updateCheckProgress = null
            checkedContainersCount = null
            checkedContainersTotal = null
            loadedListScopeId = scope
        }
        error = null
        val baseUrl = appModel.normalizedBaseUrl
        val envId = appModel.selectedEnvironment?.id
        if (baseUrl == null || envId == null) {
            containers = emptyList()
            pendingUpdates = emptyMap()
            isLoading = false
            return
        }

        isLoading = true
        try {
            val svc = appModel.service(baseUrl)
            coroutineScope {
                val updatesDeferred = async { runCatching { svc.fetchPendingContainerUpdates(envId) }.getOrNull().orEmpty() }
                val loaded = svc.fetchContainers(envId)
                if (listLoadToken != token || scope != appModel.connectionLoadId) return@coroutineScope
                containers = loaded.sortedBy { it.name.lowercase() }
                val updates = PendingContainerUpdate.actionable(
                    updatesDeferred.await(),
                    loaded.map { it.id }.toSet()
                )
                if (listLoadToken != token || scope != appModel.connectionLoadId) return@coroutineScope
                pendingUpdates = updates.associateBy { it.containerId }
                if (updates.isNotEmpty()) {
                    lastCheckFoundNoUpdates = false
                }
            }
        } catch (e: Throwable) {
            if (listLoadToken == token && scope == appModel.connectionLoadId && !e.isDockhandCancellation) {
                error = e.dockhandUserFacingMessage
            }
        } finally {
            if (listLoadToken == token) isLoading = false
        }
    }

    suspend fun checkForUpdates(appModel: AppModel) {
        if (isUpdateBusy) return
        val baseUrl = appModel.normalizedBaseUrl ?: return
        val envId = appModel.selectedEnvironment?.id ?: return
        val scopeId = appModel.connectionScopeId

        isCheckingUpdates = true
        updateCheckProgress = null
        checkedContainersCount = null
        checkedContainersTotal = null
        updateStatusBanner = null
        error = null
        try {
            val svc = appModel.service(baseUrl)
            val result = when (val op = svc.startContainerUpdateCheck(envId)) {
                is ContainerUpdateCheckOperation.Completed -> {
                    updateCheckProgress = 1f
                    checkedContainersCount = op.result.total
                    checkedContainersTotal = op.result.total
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
                                    checkedContainersCount = c
                                    checkedContainersTotal = t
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
            lastCheckFoundNoUpdates = result.updatesFound == 0
            appModel.requestDashboardRefresh()
            load(appModel)
            updateStatusBanner = if (result.updatesFound == 0) {
                "All ${result.total} containers are up to date"
            } else {
                val noun = if (result.updatesFound == 1) "update" else "updates"
                "${result.updatesFound} $noun found across ${result.total} containers"
            }
        } catch (e: Throwable) {
            if (!e.isDockhandCancellation && scopeId == appModel.connectionScopeId) {
                error = e.dockhandUserFacingMessage
            }
        } finally {
            isCheckingUpdates = false
        }
    }

    suspend fun updatePendingContainers(updates: List<PendingContainerUpdate>, appModel: AppModel) {
        if (updates.isEmpty() || isUpdateBusy) return
        val baseUrl = appModel.normalizedBaseUrl ?: return
        val envId = appModel.selectedEnvironment?.id ?: return
        val scope = appModel.connectionScope

        isUpdatingBatch = true
        updatingContainerIds = updates.map { it.containerId }.toSet()
        completedUpdateIds = emptySet()
        batchUpdateMessage = "Updating ${updates.size} container${if (updates.size == 1) "" else "s"}…"
        updateStatusBanner = null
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
                    batchUpdateMessage = event.displayMessage
                }
            }
            if (!appModel.isCurrentScope(scope)) return
            batchUpdateMessage = "Refreshing containers…"
            appModel.requestDashboardRefresh()
            load(appModel)
            if (response.summary.success > 0) {
                val noun = if (response.summary.success == 1) "container" else "containers"
                updateStatusBanner = "${response.summary.success} $noun updated"
            }
            response.failureDetails?.let { failures ->
                error = "${response.summary.failed} of ${response.summary.total} containers failed to update:\n$failures"
            }
        } catch (e: Throwable) {
            if (!e.isDockhandCancellation && appModel.isCurrentScope(scope)) {
                error = e.dockhandUserFacingMessage
            }
        } finally {
            isUpdatingBatch = false
            updatingContainerIds = emptySet()
        }
    }

    suspend fun run(action: ContainerAction, container: DockhandContainer, appModel: AppModel) {
        val baseUrl = appModel.normalizedBaseUrl ?: return
        val envId = appModel.selectedEnvironment?.id ?: return
        activeActionId = "${container.id}:${action.rawValue}"
        error = null
        try {
            appModel.service(baseUrl).containerAction(action, container.id, envId)
            actionMessage = "${container.name} ${action.completedLabel}"
            appModel.requestDashboardRefresh()
            load(appModel)
        } catch (e: Throwable) {
            if (!e.isDockhandCancellation) error = e.dockhandUserFacingMessage
        } finally {
            activeActionId = null
        }
    }

    suspend fun update(container: DockhandContainer, appModel: AppModel) {
        if (isUpdateBusy) return
        val baseUrl = appModel.normalizedBaseUrl ?: return
        val envId = appModel.selectedEnvironment?.id ?: return
        updatingContainerId = container.id
        error = null
        actionMessage = null
        try {
            val response = appModel.service(baseUrl).updateContainers(listOf(container.id), envId)
            appModel.requestDashboardRefresh()
            load(appModel)
            val failures = response.failureDetails
            if (failures != null) {
                error = failures
            } else {
                pendingUpdates = pendingUpdates.filterValues { it.containerName != container.name }
                actionMessage = "${container.name} updated"
            }
        } catch (e: Throwable) {
            if (!e.isDockhandCancellation) error = e.dockhandUserFacingMessage
        } finally {
            updatingContainerId = null
        }
    }

    fun pendingUpdate(container: DockhandContainer): PendingContainerUpdate? = pendingUpdates[container.id]

    fun isRunning(action: ContainerAction, containerId: String): Boolean =
        activeActionId == "$containerId:${action.rawValue}"

    fun container(id: String, name: String): DockhandContainer? =
        containers.firstOrNull { it.id == id } ?: containers.firstOrNull { it.name == name }
}
