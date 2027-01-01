package com.dockhand.mobile.state

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.dockhand.mobile.data.models.*
import com.dockhand.mobile.data.network.DockhandService
import com.dockhand.mobile.data.network.DockhandServiceError
import com.dockhand.mobile.data.network.dockhandUserFacingMessage
import com.dockhand.mobile.data.network.isDockhandCancellation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.io.IOException
import java.util.UUID

enum class StackRedeployStatus {
    IDLE,
    DEPLOYING,
    COMPLETE,
    FAILED,
    CANCELLED,
    MONITORING_LOST
}

private class DeploymentMonitoringLost :
    Exception("Progress unavailable. The deployment may still be running. Check the stack before deploying again.")

class StacksStore {
    var tags by mutableStateOf(StackTags())
        private set
    var stacks by mutableStateOf<List<StackSummary>>(emptyList())
        private set
    var isLoading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
    var actionMessage by mutableStateOf<String?>(null)
    var actionMessageOwner by mutableStateOf<String?>(null)
    var activeStackActionId by mutableStateOf<String?>(null)
        private set
    var activeContainerActionId by mutableStateOf<String?>(null)
        private set
    var redeployStatus by mutableStateOf(StackRedeployStatus.IDLE)
        private set
    var redeploySteps by mutableStateOf<List<String>>(emptyList())
        private set
    var redeployOutput by mutableStateOf<List<String>>(emptyList())
        private set
    var redeployError by mutableStateOf<String?>(null)
        private set
    var redeployStartedAtMs by mutableStateOf<Long?>(null)
        private set

    private var listLoadToken = UUID.randomUUID().toString()
    private var loadedListScopeId: String? = null
    private val ansiCleanup = Regex("\u001B\\[[0-?]*[ -/]*[@-~]|[ \t]+$")

    val hasPendingAction: Boolean
        get() = activeStackActionId != null || activeContainerActionId != null

    suspend fun load(appModel: AppModel) {
        val scope = appModel.connectionLoadId
        val token = UUID.randomUUID().toString()
        listLoadToken = token
        if (loadedListScopeId != scope) {
            stacks = emptyList()
            tags = StackTags()
            loadedListScopeId = scope
        }
        error = null
        val baseUrl = appModel.normalizedBaseUrl
        val envId = appModel.selectedEnvironment?.id
        if (baseUrl == null || envId == null) {
            stacks = emptyList()
            isLoading = false
            return
        }
        isLoading = true
        try {
            val svc = appModel.service(baseUrl)
            val loaded = svc.fetchStacks(envId)
            if (listLoadToken != token || scope != appModel.connectionLoadId) return
            stacks = loaded.sortedBy { it.name.lowercase() }
            isLoading = false
            val loadedTags = runCatching { svc.fetchStackTags(envId) }.getOrNull()
            if (listLoadToken != token || scope != appModel.connectionLoadId) return
            tags = loadedTags ?: StackTags()
        } catch (e: Throwable) {
            if (listLoadToken == token && scope == appModel.connectionLoadId && !e.isDockhandCancellation) {
                error = e.dockhandUserFacingMessage
            }
        } finally {
            if (listLoadToken == token) isLoading = false
        }
    }

    suspend fun run(action: StackAction, stack: StackSummary, appModel: AppModel) {
        val baseUrl = appModel.normalizedBaseUrl ?: return
        val envId = appModel.selectedEnvironment?.id ?: return
        activeStackActionId = "${stack.name}:${action.rawValue}"
        error = null
        try {
            appModel.service(baseUrl).stackAction(action, stack.name, envId)
            actionMessage = when (action) {
                StackAction.START -> "${stack.name} started"
                StackAction.STOP -> "${stack.name} stopped"
                StackAction.RESTART -> "${stack.name} restarted"
                StackAction.DOWN -> "${stack.name} brought down"
                StackAction.REDEPLOY -> "${stack.name} redeployed"
            }
            actionMessageOwner = stack.name
            appModel.requestDashboardRefresh()
            load(appModel)
        } catch (e: Throwable) {
            if (!e.isDockhandCancellation) error = e.dockhandUserFacingMessage
        } finally {
            activeStackActionId = null
        }
    }

    suspend fun redeploy(
        stack: StackSummary,
        appModel: AppModel,
        options: StackDeployOptions,
        expectedSource: GitSource? = null
    ) {
        if (hasPendingAction) return
        val baseUrl = appModel.normalizedBaseUrl ?: return
        val envId = appModel.selectedEnvironment?.id ?: return
        val scope = appModel.connectionScope

        activeStackActionId = "${stack.name}:redeploy"
        error = null
        resetRedeployProgress()
        redeployStatus = StackRedeployStatus.DEPLOYING
        redeployStartedAtMs = System.currentTimeMillis()
        redeploySteps = listOf("Starting redeploy…")

        try {
            val svc = appModel.service(baseUrl)
            val start = if (stack.isGitStack) {
                val gitStack = if (expectedSource != null) {
                    GitStackDeployment(id = expectedSource.id, stackName = stack.name, environmentId = envId)
                } else {
                    svc.resolveGitStack(stack.name, envId)
                }
                if (!appModel.isCurrentScope(scope)) throw CancellationException()
                svc.startGitStackRedeploy(gitStack, envId)
            } else {
                svc.startStackRedeploy(stack.name, envId, options)
            }
            finishDeployment(start, svc, appModel, scope)
            redeploySteps = redeploySteps + "Redeploy completed"
            actionMessage = "${stack.name} redeployed"
            actionMessageOwner = stack.name
            if (!stack.isGitStack && options.pull) {
                for (cid in stack.containerDetails.map { it.id }) {
                    runCatching { svc.clearPendingContainerUpdate(cid, envId) }
                }
            }
            appModel.requestDashboardRefresh()
            load(appModel)
        } catch (e: Throwable) {
            if (e.isDockhandCancellation || !appModel.isCurrentScope(scope)) {
                redeployStatus = StackRedeployStatus.CANCELLED
                redeploySteps = redeploySteps + "Progress monitoring cancelled"
            } else {
                redeployStatus = if (e is DeploymentMonitoringLost) StackRedeployStatus.MONITORING_LOST else StackRedeployStatus.FAILED
                redeployError = e.dockhandUserFacingMessage
                error = e.dockhandUserFacingMessage
            }
        } finally {
            activeStackActionId = null
        }
    }

    suspend fun deployCreatedStack(
        name: String,
        appModel: AppModel,
        scope: DockhandConnectionScope,
        options: StackDeployOptions
    ) {
        if (!appModel.isCurrentScope(scope) || hasPendingAction) throw CancellationException()
        val baseUrl = appModel.normalizedBaseUrl ?: throw DockhandServiceError.InvalidResponse
        val envId = scope.environmentId ?: throw DockhandServiceError.InvalidResponse
        activeStackActionId = "create:$name"
        resetRedeployProgress()
        redeployStatus = StackRedeployStatus.DEPLOYING
        redeployStartedAtMs = System.currentTimeMillis()
        redeploySteps = listOf("Deploying $name…")
        try {
            val svc = appModel.service(baseUrl)
            val start = svc.startStackRedeploy(name, envId, options)
            finishDeployment(start, svc, appModel, scope)
            appModel.requestDashboardRefresh()
            load(appModel)
        } catch (e: Throwable) {
            if (e.isDockhandCancellation || !appModel.isCurrentScope(scope)) {
                redeployStatus = StackRedeployStatus.CANCELLED
                throw CancellationException()
            }
            redeployStatus = if (e is DeploymentMonitoringLost) StackRedeployStatus.MONITORING_LOST else StackRedeployStatus.FAILED
            redeployError = e.dockhandUserFacingMessage
            throw e
        } finally {
            activeStackActionId = null
        }
    }

    fun resetRedeployProgress() {
        redeployStatus = StackRedeployStatus.IDLE
        redeploySteps = emptyList()
        redeployOutput = emptyList()
        redeployError = null
        redeployStartedAtMs = null
    }

    private suspend fun finishDeployment(
        start: StackRedeployStartResult,
        service: DockhandService,
        appModel: AppModel,
        scope: DockhandConnectionScope
    ) {
        val result = when (start) {
            is StackRedeployStartResult.Completed -> start.result
            is StackRedeployStartResult.Job -> watchJob(start.jobId, service, appModel, scope)
        }
        if (!appModel.isCurrentScope(scope)) throw CancellationException()
        applyFinalOutput(result)
        if ((result.success != true && !(result.success == null && result.status == "complete")) || result.error != null) {
            throw DockhandServiceError.Message(result.error ?: "Stack redeploy failed")
        }
        redeployStatus = StackRedeployStatus.COMPLETE
    }

    private suspend fun watchJob(
        jobId: String,
        service: DockhandService,
        appModel: AppModel,
        scope: DockhandConnectionScope
    ): StackRedeployResult {
        var cursor = 0
        var retries = 0
        while (true) {
            if (!appModel.isCurrentScope(scope)) throw CancellationException()
            val snap = try {
                val s = service.fetchStackRedeployJob(jobId)
                retries = 0
                s
            } catch (e: Throwable) {
                if (e.isDockhandCancellation || !appModel.isCurrentScope(scope)) throw CancellationException()
                val transient = e is IOException || (e is DockhandServiceError.UnexpectedStatus && e.code in 500..599)
                if (retries < 3 && transient) {
                    delay(500L shl retries)
                    retries++
                    continue
                }
                throw DeploymentMonitoringLost()
            }

            if (cursor < snap.lines.size) {
                val newLines = mutableListOf<String>()
                val newSteps = redeploySteps.toMutableList()
                for (i in cursor until snap.lines.size) {
                    val entry = snap.lines[i]
                    if (entry.event == "result") continue
                    entry.data.line?.takeIf { it.isNotEmpty() }?.let { newLines.addAll(cleanOutput(it)) }
                    entry.data.status?.takeIf { it.isNotEmpty() }?.let { st ->
                        if (newSteps.lastOrNull() != st) newSteps.add(st)
                    }
                }
                if (newLines.isNotEmpty()) redeployOutput = redeployOutput + newLines
                redeploySteps = newSteps
                cursor = snap.lines.size
            }

            if (snap.status != "running") {
                if (snap.status == "error") {
                    snap.result?.let { applyFinalOutput(it) }
                    val detail = snap.lines.asReversed().firstNotNullOfOrNull { entry ->
                        listOfNotNull(entry.data.error, entry.data.line, entry.data.status)
                            .map { it.trim() }
                            .firstOrNull { it.isNotEmpty() }
                    }
                    val msg = listOfNotNull(snap.result?.error?.trim(), detail, redeployOutput.lastOrNull())
                        .firstOrNull { it.isNotEmpty() } ?: "Stack redeploy failed"
                    throw DockhandServiceError.Message(msg)
                }
                return snap.result ?: throw DeploymentMonitoringLost()
            }
            delay(500)
        }
    }

    private fun applyFinalOutput(result: StackRedeployResult) {
        val finalLines = result.output?.let { cleanOutput(it) }.orEmpty()
        if (finalLines.isNotEmpty() && finalLines != redeployOutput) {
            redeployOutput = finalLines
        }
    }

    private fun cleanOutput(raw: String): List<String> =
        raw.lines()
            .map { it.replace(ansiCleanup, "") }
            .filter { it.trim().isNotEmpty() }

    suspend fun deleteStack(stack: StackSummary, appModel: AppModel, deleteVolumes: Boolean): Boolean {
        val baseUrl = appModel.normalizedBaseUrl ?: return false
        val envId = appModel.selectedEnvironment?.id ?: return false
        activeStackActionId = "${stack.name}:down:delete"
        error = null
        return try {
            appModel.service(baseUrl).deleteStack(stack.name, envId, deleteVolumes)
            for (attempt in 0 until 6) {
                load(appModel)
                if (stackNamed(stack.name) == null) {
                    actionMessage = if (deleteVolumes) "${stack.name} removed with volumes" else "${stack.name} removed"
                    actionMessageOwner = stack.name
                    appModel.requestDashboardRefresh()
                    return true
                }
                if (attempt < 5) delay(450)
            }
            error = "Dockhand reported success, but the stack is still present."
            false
        } catch (e: Throwable) {
            if (!e.isDockhandCancellation) error = e.dockhandUserFacingMessage
            false
        } finally {
            activeStackActionId = null
        }
    }

    suspend fun runContainerAction(
        action: ContainerAction,
        container: StackContainerDetail,
        stackName: String,
        appModel: AppModel
    ) {
        val baseUrl = appModel.normalizedBaseUrl ?: return
        val envId = appModel.selectedEnvironment?.id ?: return
        activeContainerActionId = "${container.id}:${action.rawValue}"
        error = null
        try {
            appModel.service(baseUrl).containerAction(action, container.id, envId)
            actionMessage = "${container.name} ${action.completedLabel}"
            actionMessageOwner = stackName
            appModel.requestDashboardRefresh()
            load(appModel)
        } catch (e: Throwable) {
            if (!e.isDockhandCancellation) error = e.dockhandUserFacingMessage
        } finally {
            activeContainerActionId = null
        }
    }

    fun stackNamed(name: String): StackSummary? = stacks.firstOrNull { it.name == name }

    fun actionMessageFor(stackName: String): String? =
        if (actionMessageOwner == stackName) actionMessage else null

    fun isRunning(action: StackAction, stackName: String): Boolean =
        activeStackActionId == "$stackName:${action.rawValue}"

    fun isDeleting(stackName: String): Boolean =
        activeStackActionId == "$stackName:down:delete"

    fun isRunning(action: ContainerAction, containerId: String): Boolean =
        activeContainerActionId == "$containerId:${action.rawValue}"
}
