package com.dockhand.mobile.state

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.dockhand.mobile.data.models.ContainerAction
import com.dockhand.mobile.data.models.DockhandContainer
import com.dockhand.mobile.data.models.PendingContainerUpdate
import com.dockhand.mobile.data.network.dockhandUserFacingMessage
import com.dockhand.mobile.data.network.isDockhandCancellation
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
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

    private var listLoadToken = UUID.randomUUID().toString()
    private var loadedListScopeId: String? = null

    suspend fun load(appModel: AppModel) {
        val scope = appModel.connectionLoadId
        val token = UUID.randomUUID().toString()
        listLoadToken = token
        if (loadedListScopeId != scope) {
            containers = emptyList()
            pendingUpdates = emptyMap()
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
            }
        } catch (e: Throwable) {
            if (listLoadToken == token && scope == appModel.connectionLoadId && !e.isDockhandCancellation) {
                error = e.dockhandUserFacingMessage
            }
        } finally {
            if (listLoadToken == token) isLoading = false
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
        if (updatingContainerId != null) return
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
